package app.lattice.data

import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*

/** Sends only the fixed public string below, using the server-advertised free Big Pickle model. */
class LiveInferenceTest {
    @Test fun v1PromptAdmissionAndNonemptyFork() = runBlocking { exercise(4101) }
    @Test fun v2PromptAdmissionAndNonemptyFork() = runBlocking { exercise(4102) }
    private suspend fun exercise(port: Int) {
        Assume.assumeTrue(System.getenv("LATTICE_INFERENCE_TESTS") == "1")
        val api = OpenCodeApi(ServerProfile(url = "http://127.0.0.1:$port",auth = "Basic",secret = "lattice-test-only",allowLocalHttp = true))
        api.connect()
        val free = api.discover().models.first { it.providerId == "opencode" && it.id == "big-pickle" }
        val session = api.create(free,"","")
        try {
            api.send(session.id,"Reply with exactly OK. Do not use any tools.",emptyList(),free,"","")
            var messages = api.messages(session.id)
            withTimeout(90_000) {
                while(messages.none { it.role == "assistant" && (it.text.isNotBlank() || it.error.isNotBlank()) }) {
                    delay(500); messages = api.messages(session.id)
                }
            }
            assertTrue(messages.any { it.role == "user" && it.text.contains("exactly OK") })
            val reply = messages.last { it.role == "assistant" }
            println("Engine ${api.connection.engine}: assistant text present=${reply.text.isNotBlank()}, execution error present=${reply.error.isNotBlank()}")
            assertTrue("Free model must return a real answer, not just admit input",reply.text.isNotBlank())
            api.stop(session.id)
            val fork = api.fork(session.id)
            try { assertTrue(api.messages(fork.id).isNotEmpty()) } finally { api.delete(fork.id) }
        } finally { runCatching { api.stop(session.id) }; api.delete(session.id) }
    }
}
