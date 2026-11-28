package app.lattice.data

import app.lattice.ui.markdownBlocks
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.*
import org.junit.Assert.*

class ContractTest {
    private lateinit var server: MockWebServer
    @Before fun setup() { server = MockWebServer(); server.start() }
    @After fun teardown() { server.shutdown() }
    private fun api(auth: String = "None") = OpenCodeApi(ServerProfile(url = server.url("/").toString(),allowLocalHttp = true,auth = auth,secret = "test-only",directory = "/workspace"))
    private fun response(json: String) = MockResponse().setHeader("Content-Type","application/json").setBody(json)
    private fun v2(api: OpenCodeApi) { api.restoreConnection(Connection(Engine.V2,"2.2.6",setOf("/api/session"))) }
    @Test fun detectsV2AndRequiresJsonContract() = runBlocking {
        server.enqueue(response("""{"version":"2.2.6"}""")); server.enqueue(response("""{"paths":{"/api/session":{}}}"""))
        val a = api(); assertEquals(Engine.V2,a.connect().engine)
        assertEquals("/api/info",server.takeRequest().path); assertEquals("/openapi.json",server.takeRequest().path)
    }
    @Test fun html200CannotMasqueradeAsV2() = runBlocking {
        server.enqueue(MockResponse().setBody("<html>unknown path</html>")); server.enqueue(response("""{"healthy":true,"version":"1.18.33"}""")); server.enqueue(response("""{"paths":{"/session":{}}}"""))
        assertEquals(Engine.V1,api().connect().engine)
    }
    @Test fun authenticationFailureDoesNotFallbackOrLeakSecret() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("test-only secret from server"))
        try { api("Bearer").connect(); fail() } catch(e: ApiFailure) { assertEquals(401,e.status); assertFalse(e.message!!.contains("test-only")) }
        assertEquals(1,server.requestCount)
    }
    @Test fun opaqueMessageCursorDoesNotRepeatOrder() = runBlocking {
        server.enqueue(response("""{"data":[{"id":"msg2","type":"user","text":"second","time":{"created":2}}],"cursor":{"next":"opaque +/=","previous":null}}"""))
        server.enqueue(response("""{"data":[{"id":"msg1","type":"user","text":"first","time":{"created":1}}],"cursor":{"next":null}}"""))
        val a = api(); v2(a); val rows = a.messages("ses1")
        assertEquals(listOf("msg1","msg2"),rows.map { it.id })
        assertEquals("desc",server.takeRequest().requestUrl!!.queryParameter("order"))
        val q = server.takeRequest().requestUrl!!; assertNull(q.queryParameter("order")); assertEquals("opaque +/=",q.queryParameter("cursor"))
    }
    @Test fun repeatedCursorFailsRatherThanLoopingForever() = runBlocking {
        repeat(2) { server.enqueue(response("""{"data":[],"cursor":{"next":"repeat"}}""")) }
        val a = api(); v2(a)
        try { a.sessions(); fail() } catch(_: IllegalStateException) { assertEquals(2,server.requestCount) }
    }
    @Test fun v2PromptAndModelUseInstalledContract() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(204)); server.enqueue(MockResponse().setResponseCode(204)); server.enqueue(response("{}"))
        val a = api(); v2(a)
        a.send("ses1","Hello",listOf(Attachment("note.txt","text/plain","data:text/plain;base64,SGk=")),ModelChoice("model","provider","Model"),"build","high")
        val model = wireJson.parseToJsonElement(server.takeRequest().body.readUtf8()).o()["model"].o()
        assertEquals("model",model["id"].s()); assertEquals("high",model["variant"].s()); assertNull(model["modelID"])
        assertEquals("build",wireJson.parseToJsonElement(server.takeRequest().body.readUtf8()).o()["agent"].s())
        val p = server.takeRequest(); assertEquals("/api/session/ses1/prompt",p.requestUrl!!.encodedPath)
        val b = wireJson.parseToJsonElement(p.body.readUtf8()).o(); assertEquals("Hello",b["text"].s()); assertFalse(b.containsKey("prompt")); assertEquals("note.txt",b["files"].a()[0].o()["name"].s())
    }
    @Test fun permissionShapesAreNotInterchanged() = runBlocking {
        val approval = Approval("per1","ses1","write",listOf("file"),"")
        val a = api(); v2(a); server.enqueue(MockResponse().setResponseCode(204)); a.approve(approval,"once")
        val v2 = server.takeRequest(); assertTrue(v2.path!!.startsWith("/api/session/ses1/permission/per1/reply")); assertEquals("always",wireJson.parseToJsonElement(v2.body.readUtf8()).o()["decision"].s())
        a.restoreConnection(Connection(Engine.V1,"1",emptySet())); server.enqueue(response("true")); a.approve(approval,"reject")
        val v1 = server.takeRequest(); assertTrue(v1.path!!.startsWith("/permission/per1/reply")); assertEquals("reject",wireJson.parseToJsonElement(v1.body.readUtf8()).o()["reply"].s())
    }
    @Test fun affirmativeApprovalsAreAlwaysRememberedOnBothEngines() = runBlocking {
        for(engine in Engine.entries) for(decision in listOf("once","always","reject")) {
            val a = api(); a.restoreConnection(Connection(engine,"test",emptySet()))
            server.enqueue(MockResponse().setResponseCode(204))
            a.approve(Approval("per_test","ses_test","read",listOf("/synthetic/file"),""),decision)
            val request = server.takeRequest()
            val body = wireJson.parseToJsonElement(request.body.readUtf8()).o()
            val field = if(engine == Engine.V2) "decision" else "reply"
            assertEquals(setOf(field),body.keys)
            assertEquals(if(decision == "reject") "reject" else "always",body[field].s())
        }
    }
    @Test fun redirectsAreNeverFollowedWithAuthorization() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location","http://127.0.0.1:1/collect"))
        try { api("Bearer").call("/api/info",scoped = false); fail() } catch(e: ApiFailure) { assertEquals(302,e.status) }
        assertEquals(1,server.requestCount)
    }
    @Test fun v1MessagePreservesToolsAndErrors() {
        val raw = wireJson.parseToJsonElement("""{"info":{"id":"msg1","role":"assistant","time":{"created":1},"error":{"data":{"message":"test error"}}},"parts":[{"type":"text","text":"hello"},{"type":"tool","tool":"read","callID":"call1","state":{"status":"completed","input":{"path":"file"},"output":"contents"}}]}""")
        val m = Wire.message(raw,Engine.V1); assertEquals("hello",m.text); assertEquals("read",m.blocks[1].name); assertEquals("contents",m.blocks[1].output); assertEquals("test error",m.error)
    }
    @Test fun serverDefinedV2VariantsAreRetained() {
        val x = wireJson.parseToJsonElement("""{"data":[{"id":"m","providerID":"p","name":"Model","variants":[{"id":"thoughtful"},{"id":"fast"}]}]}""")
        assertEquals(listOf("thoughtful","fast"),Wire.models(x,Engine.V2).single().variants)
    }
    @Test fun onlyConnectedV1ProvidersAreOffered() {
        val x = wireJson.parseToJsonElement("""{"connected":["p"],"all":[{"id":"p","models":{"m":{"id":"m","name":"Model","variants":{"high":{}}}}},{"id":"offline","models":{"x":{"id":"x"}}}]}""")
        val models = Wire.models(x,Engine.V1); assertEquals(1,models.size); assertEquals("p/m",models[0].key)
    }
    @Test fun insecurePublicHostsAreRejectedEvenAfterOptIn() {
        listOf("http://example.com","http://8.8.8.8","http://10.1.2.999","https://user:password@example.com","https://example.com/?token=x").forEach { url ->
            try { EndpointPolicy.validate(ServerProfile(url = url,allowLocalHttp = true)); fail("Accepted $url") } catch(_: IllegalArgumentException) { }
        }
    }
    @Test fun privateHttpRequiresExplicitConsent() {
        try { EndpointPolicy.validate(ServerProfile(url = "http://10.0.2.2:4102")); fail() } catch(_: IllegalArgumentException) { }
        assertEquals("10.0.2.2",EndpointPolicy.validate(ServerProfile(url = "http://10.0.2.2:4102",allowLocalHttp = true)).host)
    }
    @Test fun markdownHandlesUnclosedStreamingCodeAndTables() {
        val blocks = markdownBlocks("# Title\n\n```kotlin\nval x = 1")
        assertEquals("code",blocks.last().type); assertEquals("val x = 1",blocks.last().text)
        assertEquals("table",markdownBlocks("| A | B |\n|---|---|\n| 1 | 2 |").single().type)
    }
    @Test fun sessionLocationAndArchiveNormalize() {
        val s = Wire.session(wireJson.parseToJsonElement("""{"data":{"id":"ses1","title":"Shared","location":{"directory":"/project"},"time":{"updated":3,"archived":4},"parentID":"parent"}}"""))
        assertEquals("/project",s.directory); assertTrue(s.archived); assertEquals("parent",s.parentId)
    }
    @Test fun v2CommandUsesNameAndText() = runBlocking {
        val a = api(); v2(a); server.enqueue(MockResponse().setResponseCode(204))
        a.command("ses1","review","changes")
        val b = wireJson.parseToJsonElement(server.takeRequest().body.readUtf8()).o()
        assertEquals("review",b["name"].s()); assertEquals("changes",b["text"].s()); assertNull(b["command"])
    }
    @Test fun v2InlineFilesAndStructuredToolErrorsSurviveNormalization() {
        val user = Wire.message(wireJson.parseToJsonElement("""{"id":"m","type":"user","text":"file","files":[{"name":"a.txt","data":"SGk=","mime":"text/plain","source":{"type":"inline"}}]}"""),Engine.V2)
        assertEquals("data:text/plain;base64,SGk=",user.files.single().uri)
        val assistant = Wire.message(wireJson.parseToJsonElement("""{"id":"m","type":"assistant","content":[{"type":"tool","name":"read","state":{"status":"error","error":{"message":"denied"}}}]}"""),Engine.V2)
        assertEquals("denied",assistant.blocks.single().output)
    }
    @Test fun disabledV2ModelsAreNotSelectable() {
        val raw = wireJson.parseToJsonElement("""[{"id":"yes","enabled":true},{"id":"no","enabled":false}]""")
        assertEquals(listOf("yes"),Wire.models(raw,Engine.V2).map { it.id })
    }
}
