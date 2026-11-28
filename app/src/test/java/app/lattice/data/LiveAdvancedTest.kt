package app.lattice.data

import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*

/** Only the explicitly provisioned isolated V2 engine, never service discovery. */
class LiveAdvancedTest {
    private fun client(): OpenCodeApi {
        Assume.assumeTrue(System.getenv("LATTICE_LIVE_TESTS") == "1")
        return OpenCodeApi(ServerProfile(url = "http://127.0.0.1:4102",auth = "Basic",secret = "lattice-test-only",allowLocalHttp = true))
    }
    @Test fun v2SwitchesAdvertisedModelsAndAgents() = runBlocking {
        val api = client(); api.connect()
        val d = api.discover(); val model = d.models.first { it.providerId == "opencode" && it.id == "big-pickle" }
        val session = api.create(model,"","")
        try {
            for(agent in d.agents.take(2)) {
                api.call("/api/session/${session.id}/agent","POST",obj("agent" to agent.id.j()))
                assertEquals(agent.id,api.session(session.id).agent)
            }
            api.call("/api/session/${session.id}/model","POST",obj("model" to model.ref("")))
            val read = api.session(session.id)
            assertEquals(model.id,read.modelId); assertEquals(model.providerId,read.providerId)
            assertTrue(api.messages(session.id).none { it.role in listOf("assistant","user") }) // Switch audit records are expected; inference is not.
        } finally { api.delete(session.id) }
    }
    @Test fun v2PermissionRequestReplyAndReconciliation() = runBlocking {
        val api = client(); api.connect(); val session = api.create(null,"","",mode = ConversationMode.Chat)
        try {
            val result = run {
                // An explicit Chat policy check, independent of saved project grants; no file is opened.
                api.call("/api/session/${session.id}/permission","POST",obj("action" to "read".j(),
                    "resources" to JsonArray(listOf("/synthetic/${session.id}/contract-check.env".j()))))
            }
            var pending = emptyList<Approval>()
            withTimeout(10_000) {
                while(pending.isEmpty()) { pending = api.approvals().filter { it.sessionId == session.id }; if(pending.isEmpty()) delay(100) }
            }
            assertEquals("ask",result.unwrap().o()["effect"].s())
            assertEquals(result.unwrap().o()["id"].s(),pending.single().id)
            assertEquals("read",pending.single().action)
            api.approve(pending.single(),"once")
            assertTrue(api.approvals().none { it.sessionId == session.id })
            try {
                api.call("/api/session/${session.id}/permission/${pending.single().id}")
                fail("A settled request must no longer be pending")
            } catch(expected: ApiFailure) { assertEquals(404,expected.status) }
        } finally { api.delete(session.id) }
    }
}
