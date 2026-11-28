package app.lattice.data

import java.io.File
import java.io.FilterOutputStream
import java.net.URI
import java.util.Base64
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okio.BufferedSink

/** JSON streaming retains the published inline-file contract without materialising encoded copies. */
internal class StreamingPrompt(private val header: kotlinx.serialization.json.JsonObject,private val files: List<Attachment>,private val engine: Engine = Engine.V2,
    private val progress: (Long,Long) -> Unit): RequestBody() {
    override fun contentType() = "application/json".toMediaType()
    override fun isOneShot() = true
    private fun start() = if(engine == Engine.V2) header.toString().dropLast(1) + ",\"files\":["
        else kotlinx.serialization.json.JsonObject(header - "text").toString().dropLast(1) + ",\"parts\":[" + obj("type" to "text".j(),"text" to header["text"]).toString()
    private fun prefix(f: Attachment) = if(engine == Engine.V2) "{\"name\":" + f.name.j().toString() + ",\"uri\":"
        else "{\"type\":\"file\",\"mime\":" + f.mime.j().toString() + ",\"filename\":" + f.name.j().toString() + ",\"url\":"
    private fun separator(index: Int) = if(engine == Engine.V1 || index > 0) "," else ""
    private fun inlinePrefix(f: Attachment) = "data:${f.mime};base64,".j().toString().dropLast(1)
    override fun contentLength(): Long {
        fun String.bytes() = toByteArray(Charsets.UTF_8).size.toLong()
        return start().bytes() + files.mapIndexed { index,f ->
            separator(index).bytes() + prefix(f).bytes() +
                (if(f.uri.startsWith("file:")) inlinePrefix(f).bytes() + 4L*((f.size.toLong()+2)/3) + 1L else f.uri.j().toString().bytes()) + 1L
        }.sum() + 2L
    }
    override fun writeTo(sink: BufferedSink) {
        val total = files.sumOf { it.size.toLong() }; var sent = 0L
        sink.writeUtf8(start())
        files.forEachIndexed { index,f ->
            sink.writeUtf8(separator(index))
            sink.writeUtf8(prefix(f))
            if(f.uri.startsWith("file:")) {
                val source = File(URI(f.uri))
                check(source.isFile && source.length() == f.size.toLong()) { "A prepared file is missing or changed. Review attachments before retrying." }
                sink.writeUtf8(inlinePrefix(f))
                // Closing the encoder emits its final padding, not the enclosing HTTP stream.
                val nonClosing = object: FilterOutputStream(sink.outputStream()) {
                    override fun write(b: ByteArray,off: Int,len: Int) { out.write(b,off,len) }
                    override fun close() { flush() }
                }
                Base64.getEncoder().wrap(nonClosing).use { encoded -> source.inputStream().use { input ->
                    val buffer = ByteArray(32*1024)
                    while(true) { val n = input.read(buffer); if(n < 0) break; encoded.write(buffer,0,n); sent += n; progress(sent,total) }
                } }
                sink.writeUtf8("\"")
            } else { sink.writeUtf8(f.uri.j().toString()); sent += f.size; progress(sent,total) }
            sink.writeUtf8("}")
        }
        sink.writeUtf8("]}")
    }
}
