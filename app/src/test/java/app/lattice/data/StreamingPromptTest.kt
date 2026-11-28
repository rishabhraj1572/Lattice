package app.lattice.data

import java.io.File
import java.util.Base64
import kotlin.random.Random
import kotlinx.serialization.json.*
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class StreamingPromptTest {
    @Test fun paddingUnicodeEscapingAndContentLengthAreExact() {
        for(size in listOf(0,1,2,3,4,127,32767,32768,32769,100001)) {
            val source = File.createTempFile("lattice-stream-", ".bin")
            try {
                val bytes = Random(size).nextBytes(size); source.writeBytes(bytes)
                val f = Attachment("quoted \" 😃 \\ name","image/jpeg",source.toURI().toString(),size)
                val progress = mutableListOf<Long>()
                val body = StreamingPrompt(obj("text" to "text\n😃".j(),"id" to "msg_test".j()),listOf(f)) { sent,total -> assertEquals(size.toLong(),total); progress += sent }
                val buffer = Buffer(); body.writeTo(buffer)
                assertEquals(body.contentLength(),buffer.size)
                val json = wireJson.parseToJsonElement(buffer.readUtf8()).o()
                assertEquals("text\n😃",json["text"].s()); assertEquals("msg_test",json["id"].s())
                val file = json["files"].a().single().o(); assertEquals(f.name,file["name"].s())
                assertArrayEquals(bytes,Base64.getDecoder().decode(file["uri"].s().substringAfter(',')))
                assertTrue(progress.zipWithNext().all { (a,b) -> a <= b })
                if(size > 0) assertEquals(size.toLong(),progress.last())
                assertTrue(body.isOneShot())
            } finally { source.delete() }
        }
    }
    @Test fun oneHundredFilesRemainOneJsonRequestInOrder() {
        val source = File.createTempFile("lattice-100-", ".bin")
        try {
            source.writeBytes(byteArrayOf(1,2,3,4,5))
            val files = (1..100).map { Attachment("image-$it","image/jpeg",source.toURI().toString(),5) }
            AttachmentPolicy.validate(files)
            val body = StreamingPrompt(obj("text" to "all together".j()),files) { _,_ -> }
            val buffer = Buffer(); body.writeTo(buffer); assertEquals(buffer.size,body.contentLength())
            assertEquals(files.map { it.name },wireJson.parseToJsonElement(buffer.readUtf8()).o()["files"].a().map { it.o()["name"].s() })
        } finally { source.delete() }
    }
    @Test fun limitsRejectWholeSelectionNotTruncate() {
        val file = Attachment("x","image/jpeg","data:image/jpeg;base64,AA==",1)
        fun rejected(files: List<Attachment>) { assertTrue(runCatching { AttachmentPolicy.validate(files) }.isFailure) }
        rejected(List(101) { file }); rejected(listOf(file.copy(size = AttachmentPolicy.fileBytes+1)))
        rejected(List(7) { file.copy(size = AttachmentPolicy.fileBytes) }); rejected(listOf(file.copy(size = -1)))
        rejected(listOf(file.copy(uri = "file:/nonexistent-lattice-prepared-image")))
        AttachmentPolicy.validate(List(100) { file })
    }
    @Test fun noFilesAndExistingInlineFilesStillHaveExactLength() {
        for(files in listOf(emptyList(),listOf(Attachment("x","image/png","data:image/png;base64,AA==",1)))) {
            val body = StreamingPrompt(obj("text" to "".j()),files) { _,_ -> }
            val sink = Buffer(); body.writeTo(sink); assertEquals(body.contentLength(),sink.size)
            assertEquals(files.size,wireJson.parseToJsonElement(sink.readUtf8()).o()["files"].a().size)
        }
    }
    @Test fun legacyPartsStreamPrivateFilesWithExactLengthAndKeepModelPreferences() {
        val source = File.createTempFile("lattice-v1-", ".bin")
        try {
            source.writeBytes(Random(7).nextBytes(32769))
            val file = Attachment("quoted \" 😃","image/png",source.toURI().toString(),32769)
            for(files in listOf(emptyList(),listOf(file),List(100) { file })) {
                val body = StreamingPrompt(obj("text" to "legacy text\n😃".j(),"model" to obj("providerID" to "provider".j(),"modelID" to "model".j()),"variant" to "fast".j()),files,Engine.V1) { _,_ -> }
                val sink = Buffer(); body.writeTo(sink); assertEquals(body.contentLength(),sink.size)
                val value = wireJson.parseToJsonElement(sink.readUtf8()).o()
                assertFalse("text" in value); assertFalse("files" in value)
                assertEquals("fast",value["variant"].s()); assertEquals("model",value["model"].o()["modelID"].s())
                val parts = value["parts"].a(); assertEquals(files.size+1,parts.size)
                assertEquals("legacy text\n😃",parts.first().o()["text"].s())
                parts.drop(1).forEach { part ->
                    assertEquals("file",part.o()["type"].s()); assertEquals(file.name,part.o()["filename"].s())
                    assertEquals(file.mime,part.o()["mime"].s())
                    assertArrayEquals(source.readBytes(),Base64.getDecoder().decode(part.o()["url"].s().substringAfter(',')))
                }
            }
        } finally { source.delete() }
    }
}
