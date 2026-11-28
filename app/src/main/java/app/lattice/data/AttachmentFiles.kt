package app.lattice.data

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.IOException
import java.net.URI
import android.util.Base64
import android.util.Base64InputStream
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import okio.buffer
import okio.source

internal data class AttachmentAccess(val profile: ServerProfile? = null,val connection: Connection? = null,val directory: String = "")

/** Server paths never become phone paths. Reads use the advertised location-
 * scoped endpoint; only explicit UUID upload references may select an upload location. */
internal object AttachmentFilePolicy {
    fun request(file: Attachment,access: AttachmentAccess): Request {
        val uri = file.uri
        if(uri.startsWith("https://") || uri.startsWith("http://") || uri.startsWith("/api/"))
            return AttachmentRequestPolicy.request(uri,access.profile).newBuilder().header("Accept","*/*").build()
        require(file.serverFile) { "This file does not have a downloadable server address." }
        require(access.connection?.engine == Engine.V2 && access.connection.supports("/api/fs/read/*")) { "This server does not advertise file downloads. Ask for an inline file or a download link." }
        val profile = access.profile ?: throw IOException("Connect to the file's server first.")
        val path = when {
            uri.startsWith("sandbox:") -> serverUri(uri.removePrefix("sandbox:")).let { require(!it.isOpaque && it.authority.isNullOrBlank() && it.query == null && it.fragment == null && it.path.orEmpty().startsWith('/')) { "Unsupported server file address." }; it.path.orEmpty() }
            uri.startsWith("file:") -> serverUri(uri).let { require(it.authority.isNullOrBlank() && it.query == null && it.fragment == null) { "Unsupported server file address." }; it.path.orEmpty() }
            uri.contains(':') || uri.startsWith("//") -> throw IOException("Unsupported server file address.")
            else -> uri
        }
        // sandbox: marks a server path, not a separate API. The documented read
        // contract accepts a location directory. Restrict the exception to one
        // explicit /tmp/opencode/uploads/<UUID>/ directory, never arbitrary roots.
        val upload = Regex("^(/tmp/opencode/uploads/[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})/([^/]+)$").matchEntire(path)
        val directory = (upload?.groupValues?.get(1) ?: access.directory.ifBlank { profile.directory }).let { if(it == "/") it else it.trimEnd('/') }
        require(directory.isBlank() || directory.startsWith('/') && (directory == "/" || directory.drop(1).split('/').none { it.isBlank() || it == "." || it == ".." || it.contains('\\') || it.any(Char::isISOControl) })) { "Unsafe workspace directory blocked." }
        val relative = if(path.startsWith('/')) {
            val prefix = if(directory == "/") "/" else "$directory/"
            require(directory.isNotBlank() && path.startsWith(prefix)) { "The file is outside this conversation's workspace. Ask for a file inside the workspace or a download link." }
            path.removePrefix(prefix)
        } else path
        val segments = relative.split('/')
        require(relative.isNotBlank() && segments.none { it.isBlank() || it == ".." || it == "." || it.contains('\\') || it.any(Char::isISOControl) }) { "Unsafe server file path blocked." }
        val url = EndpointPolicy.validate(profile).newBuilder().addPathSegments("api/fs/read")
        segments.forEach(url::addPathSegment)
        if(directory.isNotBlank()) url.addQueryParameter("location[directory]",directory)
        return Request.Builder().url(url.build()).header("Accept","*/*").also(profile::authenticate).build()
    }
    private fun serverUri(value: String) = try { URI(value) } catch(_: java.net.URISyntaxException) { throw IllegalArgumentException("Unsupported server file address.") }
    fun safeName(name: String) = name.substringAfterLast('/').substringAfterLast('\\').filterNot { it.isISOControl() }
        .take(160).trim().trimEnd('.').ifBlank { "Attachment" }
}

internal object AttachmentFiles {
    /** Fixed-size chunks, no document byte cap. Caller owns the private target.
     * A failed/cancelled read removes it before returning. */
    suspend fun copyTo(context: Context,file: Attachment,access: AttachmentAccess,target: File) = withContext(Dispatchers.IO) {
        try {
            copy(context,file,access,target)
        } catch(x: Throwable) { target.delete(); throw x }
    }
    private suspend fun copy(context: Context,file: Attachment,access: AttachmentAccess,target: File) {
        val uri = file.uri
        val source = when {
            uri.startsWith("data:") -> {
                val comma = uri.indexOf(',')
                require(comma in 5..256 && uri.substring(0,comma).endsWith(";base64")) { "Unsupported inline file encoding." }
                // Read the existing encoded string without another full-size
                // substring/byte-array allocation before decoding to disk.
                Base64InputStream(object: InputStream() {
                    private var offset = comma+1
                    override fun read(): Int = if(offset >= uri.length) -1 else uri[offset++].code.also { require(it < 128) { "Invalid inline file encoding." } }
                    override fun read(bytes: ByteArray,start: Int,length: Int): Int {
                        if(length == 0) return 0
                        if(offset >= uri.length) return -1
                        val count = minOf(length,uri.length-offset)
                        repeat(count) { bytes[start+it] = read().toByte() }
                        return count
                    }
                },Base64.DEFAULT).source()
            }
            !file.serverFile && uri.startsWith("content:") -> (context.contentResolver.openInputStream(Uri.parse(uri)) ?: throw IOException("The original file is no longer available.")).source()
            !file.serverFile && uri.startsWith("file:") -> {
                val local = File(URI(uri)).canonicalFile
                val roots = listOf(File(context.filesDir,"attachment-drafts"),File(context.cacheDir,"captures"))
                require(roots.any { local.path.startsWith(it.canonicalPath + File.separator) }) { "Private file access blocked." }
                local.source()
            }
            else -> { AttachmentDocumentRead.copyTo(AttachmentFilePolicy.request(file,access),target); return }
        }
        source.buffer().use { input ->
            target.outputStream().use { output ->
                val chunk = ByteArray(32*1024)
                while(true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(chunk)
                    if(n < 0) break
                    output.write(chunk,0,n)
                }
            }
        }
    }
    suspend fun save(context: Context,file: Attachment,access: AttachmentAccess,destination: Uri) = withContext(Dispatchers.IO) {
        // Complete the read first so HTTP/disk failures cannot truncate an
        // existing provider document. Only the final provider write may be partial.
        val staged = File.createTempFile("document-download-",".part",context.cacheDir)
        try {
            copyTo(context,file,access,staged)
            currentCoroutineContext().ensureActive()
            context.contentResolver.openOutputStream(destination,"wt")?.use { output ->
                staged.inputStream().use { input ->
                    val chunk = ByteArray(32*1024)
                    while(true) { currentCoroutineContext().ensureActive(); val n = input.read(chunk); if(n < 0) break; output.write(chunk,0,n) }
                }
            } ?: throw IOException("The selected save location could not be opened.")
        } finally { staged.delete() }
    }
}
