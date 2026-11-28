package app.lattice.data

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.*
import org.junit.*
import org.junit.Assert.*

/** Synthetic credentials only. Never point this suite at a user's pairing link. */
class ConnectionResolverTest {
    private lateinit var server: MockWebServer
    private val code = "synthetic-pairing-code-only"
    private val token = "synthetic-session-token-only"
    @Before fun setup() { server = MockWebServer(); server.start() }
    @After fun teardown() { server.shutdown() }
    private fun json(text: String) = MockResponse().setHeader("Content-Type","application/json").setBody(text)
    private fun link() = server.url("/auth/connect/$code").toString()
    private fun input(url: String = link()) = ServerProfile(url = url,allowLocalHttp = true)
    private fun qr(vararg urls: String) = obj("code" to code.j(),"urls" to JsonArray(urls.map { it.j() })).toString()
    private suspend fun resolve(p: ServerProfile = input(), save: suspend (ServerProfile) -> Unit = {}) = ConnectionResolver().resolve(p,save)
    private inline fun failure(block: () -> Unit): Exception {
        try { block() } catch(e: Exception) { return e }
        throw AssertionError("Expected the synthetic invalid connection to fail")
    }
    private fun assertPrivate(e: Exception) {
        val visited = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Throwable,Boolean>())
        var current: Throwable? = e
        while(current != null && visited.add(current)) {
            assertFalse(current.toString().contains(code)); assertFalse(current.toString().contains(token))
            current = current.cause
        }
    }
    @Test fun parsesExactHttpsLinkWithoutUsingAuthPathAsBase() {
        val p = ConnectionInput.pairing("  https://example.opentunnel.xyz/auth/connect/$code  ")!!
        assertEquals(code,p.code); assertEquals("https://example.opentunnel.xyz/",p.urls.single().toString())
        assertFalse(p.toString().contains(code))
    }
    @Test fun parsesOfficialQrAndDeduplicatesAddresses() {
        val p = ConnectionInput.pairing(qr("https://one.example","https://one.example/","https://two.example"))!!
        assertEquals(2,p.urls.size)
    }
    @Test fun acceptsDirectHttpsAndPrefixedProxy() {
        listOf("https://example.test","https://example.test/workspace/project/opencode2").forEach {
            assertNull(ConnectionInput.pairing(it)); ConnectionInput.validate(ServerProfile(url = it))
        }
    }
    @Test fun rejectsIncompleteMalformedEncodedOrCredentialBearingLinks() {
        listOf("/auth/connect/$code","https://example.test/auth/connect/","https://example.test/auth/connect/short",
            "https://example.test/auth/connect/$code/","https://example.test/auth/connect/$code?token=$token",
            "https://example.test/auth/connect/$code#$token","https://user:$token@example.test/auth/connect/$code",
            "https://example.test/auth/%63onnect/$code","https:example.test/auth/connect/$code",
            "https://example.test\\auth\\connect\\$code","https://example.test/auth/connect/$code\nmore").forEach {
            assertPrivate(failure { ConnectionInput.validate(input(it)) })
        }
    }
    @Test fun rejectsInvalidQrShapesAndLimits() {
        listOf("{}","{broken", """{"code":1234567890123456,"urls":["https://example.test"]}""",
            """{"code":"$code","urls":"https://example.test"}""",qr(),qr(*Array(9) { "https://example.test" }),
            qr("https://example.test/api"),qr("https://user:$token@example.test"),
            """{"code":"$code","urls":[123]}""", "x".repeat(16_385)).forEach {
            assertPrivate(failure { ConnectionInput.validate(input(it)) })
        }
    }
    @Test fun unencryptedPairingRequiresExplicitPrivateAddressOptIn() {
        assertPrivate(failure { ConnectionInput.pairing(link()) })
        assertPrivate(failure { ConnectionInput.pairing("http://public.example/auth/connect/$code",true) })
        assertNotNull(ConnectionInput.pairing(link(),true))
    }
    @Test fun rejectsUnsupportedAuthenticationAndHeaderCharacters() {
        listOf(input().copy(auth = "Digest"),input().copy(secret = "unsafe\r\n$token"),input().copy(username = "bad:user"),input().copy(service = "Unknown")).forEach {
            assertPrivate(failure { ConnectionInput.validate(it) })
        }
    }
    @Test fun profileDiagnosticsNeverContainLinkOrCredential() {
        val text = input().copy(secret = token,username = token,name = code,openworkUrl = link()).toString()
        assertFalse(text.contains(code)); assertFalse(text.contains(token)); assertFalse(text.contains(server.hostName))
    }
    @Test fun redeemsJsonExactlyOnceAndPersistsBeforeReturning() = runBlocking {
        server.enqueue(json("""{"token":"$token"}"""))
        var saved: ServerProfile? = null
        val resolved = resolve { saved = it }
        assertEquals(resolved,saved); assertEquals("Basic",resolved.auth); assertEquals("opencode",resolved.username)
        assertEquals(token,resolved.secret); assertEquals(server.url("/").toString().trimEnd('/'),resolved.url)
        val r = server.takeRequest(); assertEquals("GET",r.method); assertEquals("application/json",r.getHeader("Accept"))
        assertNull(r.getHeader("Authorization")); assertEquals("/auth/connect/$code",r.path); assertEquals(1,server.requestCount)
    }
    @Test fun persistenceFailureNeverReplaysCodeOrLeaksItsCause() = runBlocking {
        server.enqueue(json("""{"token":"$token"}"""))
        val error = failure { resolve(input(qr(server.url("/").toString(),"http://127.0.0.1:1"))) { throw IllegalStateException("private $token") } }
        assertPrivate(error); assertTrue(error.message!!.contains("could not be saved securely")); assertEquals(1,server.requestCount)
    }
    @Test fun healthFailureAfterPairingRetriesOnlySavedCredential() = runBlocking {
        server.enqueue(json("""{"token":"$token"}"""))
        var saved: ServerProfile? = null
        resolve { saved = it }
        server.enqueue(json("{}").setResponseCode(401))
        failure { OpenCodeApi(saved!!).connect() }
        server.enqueue(json("""{"version":"2.4.0"}""")); server.enqueue(json("""{"paths":{"/api/session":{}}}"""))
        val restored = resolve(saved!!)
        assertEquals(Engine.V2,OpenCodeApi(restored).connect().engine)
        val requests = List(4) { server.takeRequest() }
        assertEquals(1,requests.count { it.path!!.startsWith("/auth/connect/") })
        requests.drop(1).forEach { assertEquals(Credentials.basic("opencode",token),it.getHeader("Authorization")) }
    }
    @Test fun cancellationDuringExchangeStillPersistsRedeemedCredential() = runBlocking {
        server.enqueue(json("""{"token":"$token"}""").setBodyDelay(150,TimeUnit.MILLISECONDS))
        var saved: ServerProfile? = null
        val job = launch(Dispatchers.Default) { resolve { saved = it } }
        assertNotNull(server.takeRequest(3,TimeUnit.SECONDS))
        job.cancelAndJoin()
        assertNotNull(saved); assertEquals(token,saved!!.secret); assertEquals(1,server.requestCount)
    }
    @Test fun cancellationDuringPersistenceCannotDiscardCredential() = runBlocking {
        server.enqueue(json("""{"token":"$token"}"""))
        val saving = CompletableDeferred<Unit>(); val finishSaving = CompletableDeferred<Unit>(); var persisted = false
        val job = launch(Dispatchers.Default) { resolve { saving.complete(Unit); finishSaving.await(); persisted = true } }
        withTimeout(3000) { saving.await() }; job.cancel(); finishSaving.complete(Unit); job.join()
        assertTrue(persisted); assertEquals(1,server.requestCount)
    }
    @Test fun ambiguousNetworkFailureDoesNotTrySecondAddress() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        val e = failure { resolve(input(qr(server.url("/").toString(),"http://127.0.0.1:1"))) }
        assertPrivate(e); assertTrue(e.message!!.contains("will not replay")); assertEquals(1,server.requestCount)
    }
    @Test fun preDispatchConnectionRefusalCanTryNextQrAddress() = runBlocking {
        server.enqueue(json("""{"token":"$token"}"""))
        val client = OkHttpClient.Builder().connectTimeout(200,TimeUnit.MILLISECONDS).build()
        val p = ConnectionResolver(client).resolve(input(qr("http://127.0.0.1:1",server.url("/").toString())),{})
        assertEquals(token,p.secret); assertEquals(1,server.requestCount)
    }
    @Test fun expiredCodeStopsWithoutTryingOtherAddresses() = runBlocking {
        server.enqueue(json("""{"error":"$token"}""").setResponseCode(410))
        val e = failure { resolve(input(qr(server.url("/").toString(),"http://127.0.0.1:1"))) }
        assertPrivate(e); assertEquals(410,(e as ApiFailure).status); assertEquals(1,server.requestCount)
    }
    @Test fun redirectsAreNotFollowedAndNeverForwardCredentials() = runBlocking {
        MockWebServer().use { other ->
            other.start(); server.enqueue(MockResponse().setResponseCode(302).setHeader("Location",other.url("/steal")))
            val e = failure { resolve() }; assertPrivate(e); assertEquals(302,(e as ApiFailure).status)
            assertEquals(0,other.requestCount)
        }
    }
    @Test fun rejectsHtmlAndMalformedOrOversizedPairingResponses() = runBlocking {
        listOf(MockResponse().setHeader("Content-Type","text/html").setBody("<html>$token</html>"),
            json("{bad $token"),json("[]"),json("""{"token":12345678}"""),json("""{"token":""}"""),
            json("""{"token":"${"x".repeat(8193)}"}"""),json("""{"token":"$token","extra":"${"x".repeat(17_000)}"}""")).forEach {
            server.enqueue(it); assertPrivate(failure { resolve() })
        }
    }
    @Test fun openworkHostUsesBearerAndCanonicalSameOriginProxy() = runBlocking {
        server.enqueue(json("""{"items":[{"id":"one","name":"Synthetic","path":"/workspace","opencode":{"password":"$token","baseUrl":"https://untrusted.example"}}]}"""))
        val profile = input(server.url("/prefix").toString()).copy(service = "OpenWork",auth = "Bearer",secret = token)
        val result = resolve(profile)
        assertEquals(server.url("/prefix/workspace/one/opencode2").toString(),result.url)
        assertEquals("/workspace",result.directory); assertEquals("one",result.workspaceId)
        val request = server.takeRequest(); assertEquals("/prefix/workspaces",request.path); assertEquals("Bearer $token",request.getHeader("Authorization"))
        assertFalse(result.url.contains("untrusted"))
    }
    @Test fun selectedMissingWorkspaceDoesNotSilentlySwitch() = runBlocking {
        server.enqueue(json("""{"workspaces":[{"id":"other"}]}"""))
        val e = failure { resolve(input(server.url("/").toString()).copy(service = "OpenWork",workspaceId = "missing")) }
        assertTrue(e.message!!.contains("no longer available"))
    }
    @Test fun workspaceListRejectsWrongShapeAndDeduplicatesSafeIds() = runBlocking {
        server.enqueue(json("{}"))
        assertPrivate(failure { ConnectionResolver().workspaces(input(server.url("/").toString())) })
        server.enqueue(json("""{"items":[{"id":"one"},{"id":"../unsafe"},{"id":"one"},{"id":"two"}]}"""))
        assertEquals(listOf("one","two"),ConnectionResolver().workspaces(input(server.url("/").toString())).map { it.id })
    }
    @Test fun pairingNeverRetainsPriorHostMetadataOrCredentials() = runBlocking {
        server.enqueue(json("""{"token":"$token"}"""))
        val p = resolve(input().copy(service = "OpenWork",auth = "Bearer",secret = "previous",openworkUrl = "https://old.example",workspaceId = "old"))
        assertEquals("OpenCode",p.service); assertEquals("",p.openworkUrl); assertEquals("",p.workspaceId); assertEquals(token,p.secret)
    }
}
