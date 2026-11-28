package app.lattice.data

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.RecordedRequest
import org.junit.*
import org.junit.Assert.*
import java.util.concurrent.TimeUnit

class ConversationPolicyTest {
    private lateinit var server: MockWebServer
    @Before fun setup() { server = MockWebServer(); server.start() }
    @After fun teardown() { server.shutdown() }
    private fun api(engine: Engine = Engine.V2, supported: Boolean = true) = OpenCodeApi(
        ServerProfile(url = server.url("/").toString(),allowLocalHttp = true)).also {
        it.restoreConnection(Connection(engine,"isolated-test",emptySet(),supported))
    }
    private fun reply(value: JsonElement) { server.enqueue(MockResponse().setHeader("Content-Type","application/json").setBody(value.toString())) }
    private fun preparation(initial: JsonObject,verified: JsonObject = initial,active: Boolean = false) {
        var patched = false
        server.dispatcher = object: Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val value = when {
                    request.path == "/api/session/active" || request.path == "/session/status" ->
                        if(active) obj("data" to obj("ses_test" to obj())) else obj("data" to obj())
                    request.method == "PATCH" -> { patched = true; obj() }
                    else -> obj("data" to if(patched) verified else initial)
                }
                return MockResponse().setHeader("Content-Type","application/json").setBody(value.toString())
            }
        }
    }
    private fun session(mode: ConversationMode, engine: Engine = Engine.V2) = obj("id" to "ses_test".j(),
        "metadata" to ConversationPolicy.metadata(obj("unrelated" to "preserved".j()),mode),
        (if(engine == Engine.V2) "permissions" else "permission") to ConversationPolicy.rules(mode,engine))
    @Test fun exactV2AndV1RuleShapes() {
        for(mode in ConversationMode.entries) {
            val v2 = ConversationPolicy.rules(mode,Engine.V2).single().o()
            val v1 = ConversationPolicy.rules(mode,Engine.V1).single().o()
            assertEquals(setOf("action","resource","effect"),v2.keys)
            assertEquals(setOf("permission","pattern","action"),v1.keys)
            assertEquals(if(mode == ConversationMode.Chat) "ask" else "allow",v2["effect"].s())
            assertEquals(v2["effect"],v1["action"])
        }
    }
    @Test fun metadataPreservesOtherClientsAndFutureLatticeFields() {
        val existing = obj("owner" to "synthetic".j(),"lattice" to obj("future" to true.j()))
        val updated = ConversationPolicy.metadata(existing,ConversationMode.Work)
        assertEquals(existing["owner"],updated["owner"])
        assertTrue(updated["lattice"].o()["future"].b())
        assertEquals("Work",updated["lattice"].o()["mode"].s())
    }
    @Test fun legacyPoliciesAreMigratedBeforeTheNextSend() = runBlocking {
        for(mode in ConversationMode.entries) {
            val old = JsonObject(session(mode) + mapOf(
                "metadata" to obj("unrelated" to "preserved".j(),"lattice" to obj("mode" to mode.name.j(),"policyVersion" to JsonPrimitive(1))),
                "permissions" to JsonArray(listOf(obj("action" to "*".j(),"resource" to "*".j(),"effect" to (if(mode == ConversationMode.Chat) "deny" else "ask").j())))))
            assertFalse(ConversationPolicy.verified(old,mode))
            preparation(old,session(mode))
            assertTrue(api().prepareMode("ses_test",mode).policyVerified)
            server.takeRequest(); server.takeRequest()
            val patch = server.takeRequest()
            assertEquals("PATCH",patch.method)
            val body = wireJson.parseToJsonElement(patch.body.readUtf8()).o()
            assertEquals(ConversationPolicy.rules(mode,Engine.V2),body["permissions"])
            assertEquals(2L,body["metadata"].o()["lattice"].o()["policyVersion"].n())
            server.takeRequest()
        }
    }
    @Test fun verificationRejectsExtraAllowRulesMissingVersionAndLabelOnlyPolicies() {
        val original = session(ConversationMode.Chat)
        assertTrue(ConversationPolicy.verified(original,ConversationMode.Chat))
        val altered = JsonObject(original + ("permissions" to JsonArray(ConversationPolicy.rules(ConversationMode.Chat,Engine.V2) + obj("action" to "shell".j(),"resource" to "*".j(),"effect" to "allow".j()))))
        assertFalse(ConversationPolicy.verified(altered,ConversationMode.Chat))
        assertFalse(ConversationPolicy.verified(obj("metadata" to obj("lattice" to obj("mode" to "Chat".j()))),ConversationMode.Chat))
        assertFalse(ConversationPolicy.verified(original,ConversationMode.Work))
        assertTrue(ConversationPolicy.verified(session(ConversationMode.Work,Engine.V1),ConversationMode.Work))
    }
    private fun schema(engine: Engine, patchField: String? = null): JsonObject {
        val field = if(engine == Engine.V2) "permissions" else "permission"
        val prefix = if(engine == Engine.V2) "/api" else ""
        fun operation(f: String) = obj("requestBody" to obj("content" to obj("application/json" to obj("schema" to obj("properties" to obj(f to obj(),"metadata" to obj()))))))
        return obj("paths" to obj("$prefix/session" to obj("post" to operation(field)),"$prefix/session/{sessionID}" to obj("patch" to operation(patchField ?: field))))
    }
    @Test fun capabilitiesRequireCreateAndPatchWithEngineCorrectPermissionsAndMetadata() {
        for(engine in Engine.entries) {
            assertTrue(ConversationPolicy.supported(schema(engine),engine))
            assertFalse(ConversationPolicy.supported(schema(engine,"wrong"),engine))
            assertFalse(ConversationPolicy.supported(obj(),engine))
        }
    }
    @Test fun capabilityDiscoveryResolvesLocalSchemaReferences() {
        val operation = obj("requestBody" to obj("content" to obj("application/json" to obj("schema" to obj("\$ref" to "#/components/schemas/Policy".j())))))
        val schema = obj("components" to obj("schemas" to obj("Policy" to obj("properties" to obj("metadata" to obj(),"permissions" to obj())))),
            "paths" to obj("/api/session" to obj("post" to operation),"/api/session/{sessionID}" to obj("patch" to operation)))
        assertTrue(ConversationPolicy.supported(schema,Engine.V2))
    }
    @Test fun unsupportedServerCannotCreateOrPrepareMode() = runBlocking {
        val a = api(supported = false)
        try { a.create(null,"","",mode = ConversationMode.Chat); fail() } catch(_: IllegalArgumentException) { }
        try { a.prepareMode("ses_test",ConversationMode.Chat); fail() } catch(_: IllegalArgumentException) { }
        assertEquals(0,server.requestCount)
    }
    @Test fun createIncludesBackendPolicyNotAPrompt() = runBlocking {
        reply(obj("data" to session(ConversationMode.Chat)))
        assertTrue(api().create(null,"","",mode = ConversationMode.Chat).policyVerified)
        val body = wireJson.parseToJsonElement(server.takeRequest().body.readUtf8()).o()
        assertEquals(ConversationPolicy.rules(ConversationMode.Chat,Engine.V2),body["permissions"])
        assertNull(body["text"])
    }
    @Test fun activeSessionIsNeverPatched() = runBlocking {
        preparation(session(ConversationMode.Work),active = true)
        try { api().prepareMode("ses_test",ConversationMode.Chat); fail() } catch(e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("still running"))
        }
        // The parallel details GET may be cancelled before it reaches the server.
        val requests = mutableListOf<RecordedRequest>()
        while(true) requests += server.takeRequest(100,TimeUnit.MILLISECONDS) ?: break
        assertTrue(requests.size in 1..2)
        assertTrue(requests.any { it.path == "/api/session/active" })
        assertTrue(requests.all { it.method == "GET" && it.path in setOf("/api/session/active","/api/session/ses_test") })
    }
    @Test fun matchingPolicyUsesAuthoritativeGetWithoutRedundantReadOrPatch() = runBlocking {
        preparation(session(ConversationMode.Chat))
        assertTrue(api().prepareMode("ses_test",ConversationMode.Chat).policyVerified)
        assertEquals(2,server.requestCount)
        assertEquals(setOf("/api/session/active","/api/session/ses_test"),setOf(server.takeRequest().path,server.takeRequest().path))
    }
    @Test fun preparePatchesOnlyPolicyAndPreservesUnrelatedMetadata() = runBlocking {
        preparation(session(ConversationMode.Work),session(ConversationMode.Chat))
        assertTrue(api().prepareMode("ses_test",ConversationMode.Chat).policyVerified)
        server.takeRequest(); server.takeRequest(); val patch = server.takeRequest()
        assertEquals("PATCH",patch.method)
        val body = wireJson.parseToJsonElement(patch.body.readUtf8()).o()
        assertEquals(setOf("permissions","metadata"),body.keys)
        assertEquals("preserved",body["metadata"].o()["unrelated"].s())
    }
    @Test fun serverThatDiscardsPolicyFailsClosedBeforePrompt() = runBlocking {
        preparation(session(ConversationMode.Work))
        try { api().prepareMode("ses_test",ConversationMode.Chat); fail() } catch(_: IllegalStateException) { }
        assertEquals(4,server.requestCount)
        repeat(4) { assertFalse(server.takeRequest().path!!.contains("prompt")) }
    }
    @Test fun v1UsesLegacyFieldOnlyAndVerifiesIt() = runBlocking {
        preparation(session(ConversationMode.Work,Engine.V1),session(ConversationMode.Chat,Engine.V1))
        assertTrue(api(Engine.V1).prepareMode("ses_test",ConversationMode.Chat).policyVerified)
        server.takeRequest(); server.takeRequest()
        val body = wireJson.parseToJsonElement(server.takeRequest().body.readUtf8()).o()
        assertTrue(body.containsKey("permission")); assertFalse(body.containsKey("permissions"))
    }
    @Test fun conversationPreferencesRoundTripWithoutCrossConversationState() {
        val prefs = ConversationPreferences("Work","provider/model","build","high")
        assertEquals(prefs,wireJson.decodeFromString(ConversationPreferences.serializer(),wireJson.encodeToString(ConversationPreferences.serializer(),prefs)))
        assertEquals("Chat",ConversationPreferences().mode)
    }
    @Test fun v1AppendSemanticsRequireTheFinalUniversalRule() {
        val base = session(ConversationMode.Chat,Engine.V1)
        val appended = JsonArray(ConversationPolicy.rules(ConversationMode.Work,Engine.V1) + ConversationPolicy.rules(ConversationMode.Chat,Engine.V1))
        assertTrue(ConversationPolicy.verified(JsonObject(base + ("permission" to appended)),ConversationMode.Chat))
        assertFalse(ConversationPolicy.verified(JsonObject(base + ("permission" to JsonArray(appended + obj("permission" to "read".j(),"pattern" to "*".j(),"action" to "allow".j())))),ConversationMode.Chat))
    }
    private fun Boolean.j() = JsonPrimitive(this)
}
