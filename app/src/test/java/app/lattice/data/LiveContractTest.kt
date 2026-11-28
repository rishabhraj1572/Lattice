package app.lattice.data

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*

/** Explicit opt-in: touches only dedicated test servers, never discovers the user's engines. */
class LiveContractTest {
    private fun client(port: Int): OpenCodeApi {
        Assume.assumeTrue("Set LATTICE_LIVE_TESTS=1 for isolated-engine checks",System.getenv("LATTICE_LIVE_TESTS") == "1")
        return OpenCodeApi(ServerProfile(url = "http://127.0.0.1:$port",auth = "Basic",secret = "lattice-test-only",allowLocalHttp = true))
    }
    @Test fun installedV1SessionLifecycle() = runBlocking { lifecycle(client(4101),Engine.V1) }
    @Test fun installedV2SessionLifecycle() = runBlocking { lifecycle(client(4102),Engine.V2) }
    private suspend fun lifecycle(api: OpenCodeApi, engine: Engine) {
        assertEquals(engine,api.connect().engine)
        println("$engine: connected")
        val discovery = api.discover()
        println("$engine: discovered ${discovery.models.size} models")
        assertTrue(discovery.agents.isNotEmpty())
        val session = api.create(null,"","")
        try {
            assertTrue(session.id.startsWith("ses"))
            assertTrue(api.sessions().any { it.id == session.id })
            println("$engine: created/listed")
            api.rename(session.id,"Lattice isolated lifecycle")
            assertEquals("Lattice isolated lifecycle",api.session(session.id).title)
            assertTrue(api.messages(session.id).isEmpty())
            assertTrue(api.approvals().none { it.sessionId == session.id })
            assertTrue(api.forms(session.id).isEmpty())
            println("$engine: renamed/read empty messages/forms/permissions")
            api.archive(session.id,true)
            assertTrue(api.sessions(true).any { it.id == session.id })
            println("$engine: archived")
            api.archive(session.id,false)
            assertTrue(api.sessions().any { it.id == session.id })
            println("$engine: restored")
            if(engine == Engine.V1) {
                val fork = api.fork(session.id)
                try { assertNotEquals(session.id,fork.id) } finally { api.delete(fork.id) }
            } else {
                try { api.fork(session.id); fail("V2 must reject empty forks") } catch(e: ApiFailure) { assertEquals(400,e.status) }
            }
            withTimeout(10_000) { assertEquals("lattice.connected",api.events().first()["type"].s()) }
        } finally { api.delete(session.id) }
        assertTrue(api.sessions().none { it.id == session.id })
    }
    @Test fun installedV2FormsAndCrossClientEvents() = runBlocking {
        val api = client(4102); api.connect()
        val second = client(4102); second.connect()
        val session = api.create(null,"","")
        try {
            val observed = async(start = CoroutineStart.UNDISPATCHED) {
                withTimeout(15_000) { second.events().first { it["type"].s() == "session.renamed" && it["data"].o()["sessionID"].s() == session.id } }
            }
            delay(400)
            api.rename(session.id,"Cross-client event check")
            assertEquals("session.renamed",observed.await()["type"].s())
            assertEquals("Cross-client event check",second.session(session.id).title)
            val fields = JsonArray(listOf(obj("key" to "choice".j(),"type" to "string".j(),"required" to JsonPrimitive(true))))
            api.call("/api/session/${session.id}/form","POST",obj("title" to "Isolated contract form".j(),"fields" to fields))
            val form = second.forms(session.id).single()
            second.reply(form,obj("choice" to "answer".j()))
            assertTrue(api.forms(session.id).isEmpty())
        } finally { api.delete(session.id) }
    }
}
