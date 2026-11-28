package app.lattice.data

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.mockwebserver.*
import org.junit.*
import org.junit.Assert.*

class Phase4MutationContractTest {
    private lateinit var server: MockWebServer
    @Before fun start() { server = MockWebServer(); server.start() }
    @After fun stop() { server.shutdown() }
    private fun api(ids: Boolean = true) = OpenCodeApi(ServerProfile(url = server.url("/").toString(),allowLocalHttp = true)).also {
        it.restoreConnection(Connection(Engine.V2,"test",setOf("/api/session/{sessionID}/revert/stage","/api/session/{sessionID}/revert/commit"),true,ids))
    }
    private fun reply(body: String) = server.enqueue(MockResponse().setHeader("Content-Type","application/json").setBody(body))
    private fun history() = reply("""{"data":[{"id":"msg_u","type":"user","text":"first","time":{"created":1}},{"id":"msg_a","type":"assistant","time":{"created":2}},{"id":"msg_next","type":"user","text":"later","time":{"created":3}}]}""")
    @Test fun promptUsesAdvertisedClientIdentityWithoutAnArtificialPrompt() = runBlocking {
        reply("""{"data":{"id":"msg_exact"}}""")
        assertEquals("msg_exact",api().send("ses_a","real prompt",emptyList(),null,"","",messageId = "msg_exact"))
        val body = wireJson.parseToJsonElement(server.takeRequest().body.readUtf8()).o()
        assertEquals("msg_exact",body["id"].s()); assertEquals("real prompt",body["text"].s()); assertEquals(setOf("id","text","files"),body.keys)
    }
    @Test fun unsupportedClientIdentityIsNotSent() = runBlocking {
        reply("""{"data":{"id":"msg_server"}}""")
        api(false).send("ses_a","prompt",emptyList(),null,"","",messageId = "msg_exact")
        assertFalse(wireJson.parseToJsonElement(server.takeRequest().body.readUtf8()).o().containsKey("id"))
    }
    @Test fun branchIncludesSelectedMessageAndExcludesLaterHistory() = runBlocking {
        history(); reply("""{"data":{"id":"ses_branch","fork":{"sessionID":"ses_a","boundary":{"type":"before","messageID":"msg_next"}}}}""")
        val branch = api().forkThrough("ses_a","msg_a")
        assertEquals("ses_branch",branch.id); assertEquals("ses_a",branch.forkSourceId); assertEquals("",branch.parentId)
        server.takeRequest()
        assertEquals("msg_next",wireJson.parseToJsonElement(server.takeRequest().body.readUtf8()).o()["before"].s())
    }
    @Test fun spawnedChildWrongSourceBlankAndOriginalIdsCannotConfirmForkAndAreNeverReplayed() = runBlocking {
        for(body in listOf(
            """{"id":"ses_child","parentID":"ses_a"}""",
            """{"id":"ses_branch","fork":{"sessionID":"other"}}""",
            """{"id":"","fork":{"sessionID":"ses_a"}}""",
            """{"id":"ses_a","fork":{"sessionID":"ses_a"}}""")) {
            history(); reply("""{"data":$body}""")
            val before = server.requestCount
            try { api().forkThrough("ses_a","msg_a"); fail("Unconfirmed fork accepted: $body") } catch(_: IllegalStateException) { }
            assertEquals(before+2,server.requestCount)
        }
    }
    @Test fun wireAndCachedSessionsKeepForkAndSpawnProvenanceSeparateWithBackwardCompatibleDefaults() {
        val session = Wire.session(wireJson.parseToJsonElement("""{"data":{"id":"ses_b","parentID":"spawn_parent","fork":{"sessionID":"fork_source"}}}"""))
        assertEquals("spawn_parent",session.parentId); assertEquals("fork_source",session.forkSourceId)
        assertEquals(session,wireJson.decodeFromString(ChatSession.serializer(),wireJson.encodeToString(ChatSession.serializer(),session)))
        val old = wireJson.decodeFromString(ChatSession.serializer(),"""{"id":"ses_old","parentId":"spawn_parent"}""")
        assertEquals("",old.forkSourceId); assertEquals("spawn_parent",old.parentId)
    }
    @Test fun replacementStagesExactUserBoundaryWithoutTouchingFilesThenCommitsOnce() = runBlocking {
        history(); reply("""{"data":{"messageID":"msg_u","files":[]}}"""); reply("{}")
        api().replaceTail("ses_a","msg_u","msg_next")
        server.takeRequest(); val stage = server.takeRequest(); val commit = server.takeRequest()
        val body = wireJson.parseToJsonElement(stage.body.readUtf8()).o()
        assertEquals("msg_u",body["messageID"].s()); assertFalse(body["files"].b(true))
        assertEquals("/api/session/ses_a/revert/commit",commit.path); assertEquals(3,server.requestCount)
    }
    @Test fun changedTailCannotBeDeletedAndMismatchedStageCannotCommit() = runBlocking {
        history()
        try { api().replaceTail("ses_a","msg_u","stale"); fail() } catch(_: IllegalArgumentException) { }
        assertEquals(1,server.requestCount)
        history(); reply("""{"data":{"messageID":"wrong"}}""")
        try { api().replaceTail("ses_a","msg_u","msg_next"); fail() } catch(_: IllegalStateException) { }
        assertEquals(3,server.requestCount)
    }
}
