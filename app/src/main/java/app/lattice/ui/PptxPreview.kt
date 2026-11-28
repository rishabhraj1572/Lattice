package app.lattice.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.net.URI
import java.util.zip.ZipFile

internal data class PptxSlide(val paragraphs: List<String>,val images: List<String>)
internal data class PptxDeck(val slides: List<PptxSlide>)

/** A bounded, read-only OOXML preview. Never extracts ZIP paths, resolves external
 * relationships, reads notes/macros, or executes slide content. Not a layout engine. */
internal object PptxPreview {
    private const val drawing = "http://schemas.openxmlformats.org/drawingml/2006/main"
    private const val office = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val presentation = "http://schemas.openxmlformats.org/presentationml/2006/main"
    private const val relationships = "http://schemas.openxmlformats.org/package/2006/relationships"
    private data class Rel(val type: String,val path: String)

    private class Archive(file: File,val check: () -> Unit): java.io.Closeable {
        val zip = ZipFile(file)
        var remaining = 32*1024*1024
        init {
            try {
                val names = HashSet<String>()
                val entries = zip.entries()
                while(entries.hasMoreElements()) {
                    check()
                    val entry = entries.nextElement()
                    require(names.add(entry.name) && names.size <= 10_000) { "Ambiguous or oversized archive" }
                }
            } catch(e: Exception) { zip.close(); throw e }
        }
        fun bytes(path: String,limit: Int = 2*1024*1024): ByteArray {
            check()
            val entry = zip.getEntry(path) ?: throw IOException("Missing slide part")
            require(!entry.isDirectory && entry.size <= limit) { "Preview part is too large" }
            return zip.getInputStream(entry).use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(16*1024)
                while(true) {
                    check()
                    val n = input.read(buffer)
                    if(n < 0) break
                    require(output.size()+n <= limit && n <= remaining) { "Preview budget exceeded" }
                    remaining -= n; output.write(buffer,0,n)
                }
                output.toByteArray()
            }
        }
        fun xml(path: String,visit: (XmlPullParser,Int) -> Unit) {
            val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }.newPullParser()
            // Token mode rejects DTDs before any entity can be expanded. XML input
            // stays in memory under a separate budget; no URL/entity resolver exists.
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL,false)
            parser.setInput(ByteArrayInputStream(bytes(path)),null)
            var tokens = 0
            while(true) {
                check()
                val event = parser.nextToken()
                require(++tokens <= 100_000 && parser.depth <= 128) { "XML complexity exceeded" }
                require(event != XmlPullParser.DOCDECL) { "DTDs are not supported" }
                if(event == XmlPullParser.END_DOCUMENT) break
                if(event == XmlPullParser.ENTITY_REF) require(parser.text != null) { "Unknown entity" }
                visit(parser,event)
            }
        }
        fun rels(part: String): Map<String,Rel> {
            val relPath = part.substringBeforeLast('/')+"/_rels/"+part.substringAfterLast('/')+".rels"
            if(zip.getEntry(relPath) == null) return emptyMap()
            val result = LinkedHashMap<String,Rel>()
            xml(relPath) { p,event ->
                if(event == XmlPullParser.START_TAG && p.namespace == relationships && p.name == "Relationship") {
                    val id = p.getAttributeValue(null,"Id").orEmpty()
                    val target = p.getAttributeValue(null,"Target").orEmpty()
                    val type = p.getAttributeValue(null,"Type").orEmpty()
                    if(p.getAttributeValue(null,"TargetMode").orEmpty().equals("External",true)) return@xml
                    val resolved = resolve(part,target) ?: return@xml
                    require(id.isNotBlank() && !result.containsKey(id)) { "Invalid relationship" }
                    result[id] = Rel(type,resolved)
                }
            }
            return result
        }
        override fun close() = zip.close()
    }
    internal fun resolve(part: String,target: String): String? = runCatching {
        val uri = URI(target)
        if(uri.isAbsolute || uri.rawAuthority != null || uri.rawQuery != null || uri.rawFragment != null || target.contains('\\')) return null
        val path = uri.path ?: return null
        val segments = ArrayDeque<String>()
        val combined = if(path.startsWith('/')) path else part.substringBeforeLast('/')+"/"+path
        for(segment in combined.split('/')) when(segment) {
            "", "." -> Unit
            ".." -> if(segments.isEmpty()) return null else segments.removeLast()
            else -> { if(segment.any { it.code < 32 } || segment.contains(':')) return null; segments.addLast(segment) }
        }
        segments.joinToString("/").takeIf { it.isNotEmpty() }
    }.getOrNull()

    fun read(file: File,check: () -> Unit = {}): PptxDeck = Archive(file,check).use { archive ->
        val part = "ppt/presentation.xml"
        val rels = archive.rels(part)
        val paths = mutableListOf<String>()
        archive.xml(part) { p,event ->
            if(event == XmlPullParser.START_TAG && p.namespace == presentation && p.name == "sldId") {
                val rel = rels[p.getAttributeValue(office,"id")] ?: throw IOException("Missing slide relationship")
                require(rel.type == "$office/slide" && paths.size < 250) { "Unsupported or oversized slide list" }
                paths += rel.path
            }
        }
        require(paths.isNotEmpty()) { "No slides" }
        var textBudget = 500_000
        PptxDeck(paths.map { path ->
            val slideRels = archive.rels(path)
            val paragraphs = mutableListOf<String>()
            val images = mutableListOf<String>()
            var paragraph: StringBuilder? = null
            var slideText = 0
            var inText = false
            fun append(value: String) {
                textBudget -= value.length; slideText += value.length
                require(textBudget >= 0 && slideText <= 64_000 && (paragraph?.length ?: 0)+value.length <= 16_000) { "Too much slide text" }
                paragraph?.append(value)
            }
            archive.xml(path) { p,event ->
                when(event) {
                    XmlPullParser.START_TAG -> when {
                        p.namespace == drawing && p.name == "p" -> paragraph = StringBuilder()
                        p.namespace == drawing && p.name == "t" -> inText = true
                        p.namespace == drawing && p.name == "br" -> if(paragraph != null) append("\n")
                        p.namespace == drawing && p.name == "blip" -> {
                            val rel = slideRels[p.getAttributeValue(office,"embed")]
                            if(rel?.type == "$office/image" && rel.path !in images) {
                                require(images.size < 24) { "Too many slide images" }; images += rel.path
                            }
                        }
                    }
                    XmlPullParser.TEXT,XmlPullParser.CDSECT,XmlPullParser.ENTITY_REF -> if(inText) {
                        append(p.text.orEmpty())
                    }
                    XmlPullParser.END_TAG -> when {
                        p.namespace == drawing && p.name == "t" -> inText = false
                        p.namespace == drawing && p.name == "p" -> {
                            paragraph?.toString()?.trim()?.takeIf(String::isNotEmpty)?.let {
                                require(paragraphs.size < 512) { "Too many slide paragraphs" }; paragraphs.add(it)
                            }
                            paragraph = null
                        }
                    }
                }
            }
            PptxSlide(paragraphs,images)
        })
    }

    fun image(file: File,path: String,check: () -> Unit = {}): Bitmap = Archive(file,check).use { archive ->
        val bytes = archive.bytes(path,8*1024*1024)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
        require(bounds.outWidth in 1..40_000 && bounds.outHeight in 1..40_000) { "Unsupported image" }
        var sample = 1
        while(bounds.outWidth/sample > 1200 || bounds.outHeight/sample > 1600) sample *= 2
        check()
        BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply { inSampleSize = sample }) ?: throw IOException("Unsupported image")
    }
}
