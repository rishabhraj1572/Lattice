package app.lattice.data

import java.util.Base64
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*

/** Fixed, public synthetic inputs only; free advertised model, isolated engine ports. */
class LiveInputTest {
    private suspend fun client(port: Int): OpenCodeApi {
        Assume.assumeTrue(System.getenv("LATTICE_INFERENCE_TESTS") == "1")
        return OpenCodeApi(ServerProfile(url = "http://127.0.0.1:$port",auth = "Basic",secret = "lattice-test-only",allowLocalHttp = true)).apply { connect() }
    }
    @Test fun v1AttachmentAdmissionAndRealCancellation() = runBlocking { attachmentAndStop(4101) }
    @Test fun v2AttachmentAdmissionAndRealCancellation() = runBlocking { attachmentAndStop(4102) }
    private suspend fun attachmentAndStop(port: Int) {
        val api = client(port)
        val free = api.discover().models.first { it.key == "opencode/big-pickle" }
        val session = api.create(free,"","")
        try {
            val bytes = "LATTICE_PUBLIC_ATTACHMENT_CHECK\n".toByteArray()
            val file = Attachment("lattice-public-check.txt","text/plain","data:text/plain;base64,${Base64.getEncoder().encodeToString(bytes)}",bytes.size)
            api.send(session.id,"Explain native Android architecture at length, in 30 numbered paragraphs. Do not use tools. The attached synthetic text is public test data.",listOf(file),free,"","")
            withTimeout(20_000) { while(session.id !in api.active()) delay(50) }
            api.stop(session.id)
            withTimeout(20_000) { while(session.id in api.active()) delay(100) }
            val users = api.messages(session.id).filter { it.role == "user" }
            assertEquals(1,users.size)
            assertTrue("The server must preserve the attached file",users.single().files.any { it.name == file.name })
        } finally { runCatching { api.stop(session.id) }; api.delete(session.id) }
    }
    @Test fun v2ServerAdvertisedCommandProducesRealReply() = runBlocking {
        val api = client(4102)
        val d = api.discover()
        assertTrue("Provision the documented isolated command first","lattice-public-check" in d.commands)
        val free = d.models.first { it.key == "opencode/big-pickle" }
        val session = api.create(free,"","")
        try {
            api.command(session.id,"lattice-public-check","")
            var messages = api.messages(session.id)
            withTimeout(90_000) {
                while(messages.none { it.role == "assistant" && it.text.contains("LATTICE_COMMAND_OK") }) {
                    delay(500); messages = api.messages(session.id)
                    assertTrue("Command returned an execution error",messages.none { it.error.isNotBlank() })
                }
            }
            assertTrue(messages.any { it.role == "assistant" && it.text.contains("LATTICE_COMMAND_OK") })
        } finally { runCatching { api.stop(session.id) }; api.delete(session.id) }
    }
}
