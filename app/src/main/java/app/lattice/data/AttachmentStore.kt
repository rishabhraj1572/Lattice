package app.lattice.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.OpenableColumns
import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.builtins.ListSerializer

object AttachmentPolicy {
    const val count = 100
    const val fileBytes = 20 * 1024 * 1024
    const val totalBytes = 128L * 1024 * 1024
    const val imageEdge = 2560
    fun validate(files: List<Attachment>) {
        require(files.size <= count) { "Select at most 100 attachments. Nothing was discarded or sent." }
        require(files.all { it.size in 0..fileBytes } && files.sumOf { it.size.toLong() } <= totalBytes) {
            "Prepared files exceed Lattice's 20 MiB per-file or 128 MiB total limit. Remove files or reduce their size; the request was not split."
        }
        require(files.all { !it.uri.startsWith("file:") || java.io.File(java.net.URI(it.uri)).let { source -> source.isFile && source.length() == it.size.toLong() } }) {
            "A prepared file is missing or changed. Review and reselect attachments; nothing was sent."
        }
    }
    const val disclosure = "Up to 100 attachments in one request. Images are optimised to at most 2560 px (JPEG quality 92); inspect fine text before sending. Other files remain unchanged. Lattice allows 20 MiB per prepared file / 128 MiB total. This server advertises no image-count or tunnel-size limit, and the selected model may have lower vision/context limits. All files are submitted together; nothing is silently dropped or split. Server rejection may still occur."
}

/** Private, file-backed preparation. One sampled image decoded at a time; never 100 base64 strings. */
class AttachmentStore(private val context: Context) {
    private val root = File(context.filesDir,"attachment-drafts").apply { mkdirs() }
    private val transient = File(root,"temporary").apply { mkdirs() }
    private fun manifest(key: String) = File(root,java.security.MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) } + ".json")
    fun save(key: String,files: List<Attachment>) {
        val target = AtomicFile(manifest(key))
        val stream = target.startWrite()
        try { stream.write(wireJson.encodeToString(ListSerializer(Attachment.serializer()),files).toByteArray()); target.finishWrite(stream) }
        catch(x: Throwable) { target.failWrite(stream); throw x }
    }
    private fun manifestFiles(key: String): List<Attachment> = if(!manifest(key).exists() && !File(manifest(key).path + ".bak").exists()) emptyList() else
        wireJson.decodeFromString(ListSerializer(Attachment.serializer()),AtomicFile(manifest(key)).openRead().bufferedReader().use { it.readText() })
    fun load(key: String): List<Attachment> = manifestFiles(key)
        .also { files -> require(files.all { !it.uri.startsWith("file:") || File(Uri.parse(it.uri).path.orEmpty()).isFile }) { "A saved attachment is missing. Review and reselect the files; nothing was sent." } }
    /** Ownership does not depend on files still existing: rollback must also be
     * able to remove its own manifest after an interrupted or failed copy. */
    fun clearIfMatches(key: String,files: List<Attachment>) { if(manifestFiles(key) == files) clear(key) }
    fun clear(key: String) { AtomicFile(manifest(key)).delete() }
    /** Copy first: a failed privacy transition leaves every original file usable. */
    suspend fun copyForPrivacy(files: List<Attachment>,temporary: Boolean): List<Attachment> {
        val created = mutableListOf<File>()
        try {
            return files.map { attachment ->
                currentCoroutineContext().ensureActive()
                val source = if(attachment.uri.startsWith("file:")) File(Uri.parse(attachment.uri).path.orEmpty()) else return@map attachment
                val parent = source.parentFile?.canonicalFile ?: return@map attachment
                if(parent !in listOf(root.canonicalFile,transient.canonicalFile)) return@map attachment
                val targetRoot = if(temporary) transient else root
                if(source.parentFile?.canonicalFile == targetRoot.canonicalFile) attachment else {
                    val target = File(targetRoot,UUID.randomUUID().toString()); created += target
                    source.inputStream().use { input -> target.outputStream().use { output ->
                        val buffer = ByteArray(32*1024)
                        while(true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buffer); if(n < 0) break
                            output.write(buffer,0,n)
                        }
                    } }
                    currentCoroutineContext().ensureActive()
                    attachment.copy(uri = Uri.fromFile(target).toString())
                }
            }
        } catch(x: Throwable) { created.forEach(File::delete); throw x }
    }
    fun discard(files: List<Attachment>) { files.forEach { f ->
        if(f.uri.startsWith("file:")) File(Uri.parse(f.uri).path.orEmpty()).takeIf { file -> file.parentFile?.canonicalFile?.let { it == root.canonicalFile || it == transient.canonicalFile } == true }?.delete()
    } }
    fun clearManifests() { root.listFiles()?.filter { it.extension in setOf("json","bak","new") }?.forEach { it.delete() } }
    fun clearTemporary() {
        transient.listFiles()?.filter(File::isFile)?.forEach(File::delete)
        // Only generated one-file viewer copies owned by this app, never downloads.
        File(context.cacheDir,"file-previews").listFiles()?.filter(File::isDirectory)?.forEach { directory ->
            directory.listFiles()?.filter(File::isFile)?.forEach(File::delete); directory.delete()
        }
    }
    fun prune(protected: List<Attachment> = emptyList()) {
        val manifests = root.listFiles()?.filter { it.extension == "json" }.orEmpty()
        val owned = (protected + manifests.flatMap { runCatching { wireJson.decodeFromString(ListSerializer(Attachment.serializer()),it.readText()) }.getOrDefault(emptyList()) })
            .map { Uri.parse(it.uri).path }.toSet()
        root.listFiles()?.filter { it.isFile && it.extension != "json" && it.path !in owned && System.currentTimeMillis()-it.lastModified() > 24*60*60*1000L }?.forEach { it.delete() }
        // Never remove an in-flight/recreated capture at startup. Abandoned raw
        // captures have a bounded lifetime; confirmed files live in the manifest.
        File(context.cacheDir,"captures").listFiles()?.filter {
            it.isFile && System.currentTimeMillis()-it.lastModified() > 24*60*60*1000L
        }?.forEach(File::delete)
    }
    fun discardCaptures(uris: List<Uri>) {
        val captures = File(context.cacheDir,"captures").canonicalFile
        uris.filter { it.authority == "${context.packageName}.camera" && it.pathSegments.firstOrNull() == "captures" }.forEach { uri ->
            File(captures,uri.lastPathSegment.orEmpty()).takeIf { it.canonicalFile.parentFile == captures }?.delete()
        }
    }
    suspend fun prepare(uri: Uri,temporary: Boolean = false): Attachment {
        currentCoroutineContext().ensureActive()
        val resolver = context.contentResolver
        var name = "Attachment"
        resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use { c -> if(c.moveToFirst()) name = c.getString(0) ?: name }
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        val output = File(if(temporary) transient else root,UUID.randomUUID().toString())
        try {
            if(mime.startsWith("image/") && mime !in listOf("image/gif","image/svg+xml")) {
                val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver,uri)) { decoder,info,_ ->
                    val scale = (AttachmentPolicy.imageEdge.toFloat()/maxOf(info.size.width,info.size.height)).coerceAtMost(1f)
                    decoder.setTargetSize((info.size.width*scale).toInt().coerceAtLeast(1),(info.size.height*scale).toInt().coerceAtLeast(1))
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
                val alpha = bitmap.hasAlpha()
                try { output.outputStream().use { check(bitmap.compress(if(alpha) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG,92,it)) } }
                finally { bitmap.recycle() }
                currentCoroutineContext().ensureActive()
                require(output.length() <= AttachmentPolicy.fileBytes) { "Optimised image exceeds 20 MiB. No files were added." }
                return Attachment(name.substringBeforeLast('.',name) + if(alpha) ".png" else ".jpg",if(alpha) "image/png" else "image/jpeg",Uri.fromFile(output).toString(),output.length().toInt())
            }
            resolver.openInputStream(uri)?.use { source -> output.outputStream().use { sink ->
                val buffer = ByteArray(32*1024); var total = 0
                while(true) { currentCoroutineContext().ensureActive(); val n = source.read(buffer); if(n < 0) break
                    total += n; require(total <= AttachmentPolicy.fileBytes) { "This file exceeds 20 MiB. No files were added." }; sink.write(buffer,0,n) }
            } } ?: throw IOException("This attachment could not be read.")
            return Attachment(name,mime,Uri.fromFile(output).toString(),output.length().toInt())
        } catch(x: Throwable) { output.delete(); throw x }
    }
}
