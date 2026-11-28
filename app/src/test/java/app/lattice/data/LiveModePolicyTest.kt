package app.lattice.data

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*

/** Explicit isolated listeners only; policy evaluations do not execute any tools. */
class LiveModePolicyTest {
    private fun client(port: Int): OpenCodeApi {
        Assume.assumeTrue(System.getenv("LATTICE_LIVE_TESTS") == "1")
        require(port in listOf(4101,4102))
        return OpenCodeApi(ServerProfile(url = "http://127.0.0.1:$port",auth = "Basic",secret = "lattice-test-only",allowLocalHttp = true))
    }
    @Test fun v2ChatAsksAndWorkAllowsEveryActionWithoutApprovals() = runBlocking {
        val a = client(4102); assertTrue(a.connect().sessionPolicies)
        val session = a.create(null,"","",mode = ConversationMode.Chat)
        try {
            assertTrue(a.prepareMode(session.id,ConversationMode.Chat).policyVerified)
            for(agent in listOf("build","plan")) for(action in listOf("read","edit","shell","question","execute","subagent","synthetic_plugin_tool")) {
                val result = a.call("/api/session/${session.id}/permission","POST",obj("agent" to agent.j(),"action" to action.j(),"resources" to JsonArray(listOf("/synthetic/${session.id}/$agent/$action".j()))))
                assertEquals("ask",result.unwrap().o()["effect"].s())
                a.approve(a.approvals().single { it.sessionId == session.id },"reject")
            }
            assertTrue(a.approvals().none { it.sessionId == session.id })
            assertTrue(a.prepareMode(session.id,ConversationMode.Work).policyVerified)
            for(agent in listOf("build","plan")) for(action in listOf("read","edit","shell","question","execute","subagent","synthetic_plugin_tool")) {
                val result = a.call("/api/session/${session.id}/permission","POST",obj("agent" to agent.j(),"action" to action.j(),"resources" to JsonArray(listOf("/synthetic/${session.id}/$agent/$action".j()))))
                assertEquals("allow",result.unwrap().o()["effect"].s())
            }
            assertTrue(a.approvals().none { it.sessionId == session.id })
            assertTrue(a.prepareMode(session.id,ConversationMode.Chat).policyVerified)
            assertTrue(a.messages(session.id).none { it.role in listOf("user","assistant") })
        } finally { a.delete(session.id) }
    }
    @Test fun v2AlwaysApprovalSurvivesRepeatedPreparationAndModeSwitches() = runBlocking {
        val a = client(4102); assertTrue(a.connect().sessionPolicies)
        val session = a.create(null,"","",mode = ConversationMode.Chat)
        suspend fun evaluate() = a.call("/api/session/${session.id}/permission","POST",obj("action" to "read".j(),
            "resources" to JsonArray(listOf("/synthetic/${session.id}/remembered.txt".j())),
            "save" to JsonArray(listOf("/synthetic/${session.id}/remembered.txt".j())))).unwrap().o()["effect"].s()
        try {
            assertEquals("ask",evaluate())
            a.approve(a.approvals().single { it.sessionId == session.id },"once")
            repeat(3) {
                assertTrue(a.prepareMode(session.id,ConversationMode.Chat).policyVerified)
                assertEquals("allow",evaluate())
                assertTrue(a.approvals().none { it.sessionId == session.id })
            }
            assertTrue(a.prepareMode(session.id,ConversationMode.Work).policyVerified)
            assertTrue(a.prepareMode(session.id,ConversationMode.Chat).policyVerified)
            assertEquals("allow",evaluate())
            assertTrue(a.approvals().none { it.sessionId == session.id })
            assertTrue(a.messages(session.id).isEmpty())
        } finally { a.delete(session.id) }
    }
    @Test fun v1DoesNotAdvertiseUnverifiedModeEnforcement() = runBlocking {
        val a = client(4101); assertEquals(Engine.V1,a.connect().engine); assertFalse(a.connection.sessionPolicies)
        for(mode in ConversationMode.entries) {
            try { a.create(null,"","",mode = mode); fail("Unverified V1 modes must fail closed") } catch(_: IllegalArgumentException) { }
        }
        assertNotNull(a.sessions()) // The existing inventory/history transport remains usable.
    }
}
