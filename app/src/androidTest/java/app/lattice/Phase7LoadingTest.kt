package app.lattice

import android.app.Instrumentation
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.lattice.data.*
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import okhttp3.mockwebserver.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Separate Application, preference file, attachment roots and in-memory Room.
 * The normal app's settings/cache are never opened; all HTTP is loopback. */
class Phase7LoadingApplication: LatticeApplication() {
    val fixtureRoot by lazy { File(super.getCacheDir(),"phase7-loading-${UUID.randomUUID()}").apply { mkdirs() } }
    val fixtureScope = CoroutineScope(SupervisorJob()+Dispatchers.IO)
    override val settings by lazy { Settings(PreferenceDataStoreFactory.create(scope = fixtureScope) { File(fixtureRoot,"test.preferences_pb") }) }
    val fixtureDatabase by lazy { Room.inMemoryDatabaseBuilder(this,LatticeDatabase::class.java).build() }
    override val cache by lazy { LocalCache(fixtureDatabase) { true } }
    override fun getFilesDir() = File(fixtureRoot,"files").apply { mkdirs() }
    override fun getCacheDir() = File(fixtureRoot,"cache").apply { mkdirs() }
}

@RunWith(AndroidJUnit4::class)
class Phase7LoadingTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val store = ViewModelStore()
    private lateinit var app: Phase7LoadingApplication
    private lateinit var vm: ChatViewModel
    private lateinit var server: MockWebServer
    private lateinit var profile: ServerProfile
    private val requested = AtomicInteger()
    private var gate = CountDownLatch(0)
    private var snapshotStatus = 200
    private var empty = false
    private val session = ChatSession("synthetic-load","Synthetic loading")
    private fun waitFor(check: () -> Boolean) = ui.waitUntil(10_000,check)
    private fun sessionJson(id: String) = """{"id":"$id","title":"Synthetic loading","location":{"directory":"/synthetic"}}"""
    @Before fun setup() {
        assertEquals("app.lattice.debug",ui.activity.packageName)
        app = Instrumentation.newApplication(Phase7LoadingApplication::class.java,ui.activity) as Phase7LoadingApplication
        server = MockWebServer()
        server.dispatcher = object: Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                assertEquals("Loading tests must not mutate the server","GET",request.method)
                val path = request.requestUrl!!.encodedPath
                val json = when {
                    path == "/api/info" -> """{"version":"2.4.0"}"""
                    path == "/openapi.json" -> """{"paths":{"/api/session":{}}}"""
                    path.endsWith("/message") -> {
                        requested.incrementAndGet()
                        check(gate.await(8,TimeUnit.SECONDS)) { "Synthetic snapshot gate timed out" }
                        if(snapshotStatus != 200) return MockResponse().setResponseCode(snapshotStatus)
                        if(empty) "[]" else """[{"id":"synthetic-message","type":"assistant","content":[{"type":"text","text":"Network content"}]}]"""
                    }
                    path.startsWith("/api/session/") && !path.endsWith("/form") && path != "/api/session/active" -> sessionJson(path.substringAfterLast('/'))
                    path == "/api/session/active" -> "{}"
                    else -> "[]"
                }
                return MockResponse().setHeader("Content-Type","application/json").setBody(json)
            }
        }
        server.start()
        profile = ServerProfile(id = "phase7-loading-${UUID.randomUUID()}",url = server.url("/").toString(),directory = "/synthetic",allowLocalHttp = true)
        ui.runOnIdle {
            vm = ViewModelProvider(store,object: ViewModelProvider.Factory {
                override fun <T: ViewModel> create(modelClass: Class<T>): T {
                    @Suppress("UNCHECKED_CAST") return ChatViewModel(app) as T
                }
            })[ChatViewModel::class.java]
        }
        waitFor { vm.state.value.ready }
        ui.runOnIdle { vm.selectProfile(profile) }
        waitFor { vm.state.value.connected && !vm.state.value.loading }
    }
    @After fun cleanup() {
        gate.countDown()
        if(::vm.isInitialized) ui.runOnIdle { store.clear() }
        if(::server.isInitialized) server.shutdown()
        if(::app.isInitialized) {
            app.fixtureDatabase.close()
            runBlocking { app.fixtureScope.coroutineContext[Job]!!.cancelAndJoin() }
            app.cleanupScope.cancel()
            // Only this fresh UUID-named synthetic application's tree.
            app.fixtureRoot.walkBottomUp().forEach { it.delete() }
        }
    }
    private fun openGated(opening: ChatSession = session) {
        gate = CountDownLatch(1)
        val before = requested.get()
        ui.runOnIdle { vm.openSession(opening) }
        waitFor { requested.get() > before }
    }
    @Test fun emptyCacheDoesNotEndLoadingBeforeOwnedNetworkMessagesArrive() {
        openGated()
        ui.runOnIdle { assertTrue(vm.state.value.loading); assertTrue(vm.state.value.messages.isEmpty()) }
        gate.countDown()
        waitFor { !vm.state.value.loading }
        assertEquals("Network content",vm.state.value.messages.single().text)
    }
    @Test fun nonemptyCacheAppearsImmediatelyWithoutLoadingWhileServerRefreshes() {
        runBlocking { app.cache.messages(LocalCache.scope(profile),session.id,listOf(ChatMessage("cached","assistant",listOf(ContentBlock("text","Cached content"))))) }
        openGated()
        ui.runOnIdle { assertFalse(vm.state.value.loading); assertEquals("Cached content",vm.state.value.messages.single().text) }
        gate.countDown()
        waitFor { vm.state.value.messages.singleOrNull()?.text == "Network content" }
        assertEquals("Network content",vm.state.value.messages.single().text)
    }
    @Test fun reopeningVisibleSessionKeepsItsContentWithoutASecondLoader() {
        openGated(); gate.countDown()
        waitFor { !vm.state.value.loading }
        openGated()
        ui.runOnIdle { assertFalse(vm.state.value.loading); assertEquals("Network content",vm.state.value.messages.single().text) }
        gate.countDown()
    }
    @Test fun trueEmptySnapshotAndFailedSnapshotBothFinishLoading() {
        empty = true; openGated(); gate.countDown()
        waitFor { !vm.state.value.loading }
        assertTrue(vm.state.value.messages.isEmpty())
        snapshotStatus = 403; openGated(); gate.countDown()
        waitFor { !vm.state.value.loading && vm.state.value.error != null }
    }
    @Test fun unrelatedActionFailureDoesNotEndThePendingMessageLoader() {
        openGated(session.copy(mode = ConversationMode.Chat.name))
        // A local policy rejection only; the dispatcher refuses every mutation.
        lateinit var rejected: Job
        ui.runOnIdle { rejected = vm.command("synthetic-never-sent","") }
        runBlocking { rejected.join() }
        ui.runOnIdle { assertNotNull(vm.state.value.error); assertTrue(vm.state.value.loading) }
        gate.countDown()
        waitFor { !vm.state.value.loading }
        assertEquals("Network content",vm.state.value.messages.single().text)
    }
    @Test fun staleReadCannotEndTheNextSessionsLoadingAndNewChatCancelsIt() {
        openGated()
        ui.runOnIdle { vm.openSession(session.copy(id = "synthetic-next")) }
        waitFor { requested.get() == 2 }
        ui.runOnIdle { assertEquals("synthetic-next",vm.state.value.current!!.id); assertTrue(vm.state.value.loading); vm.newChat() }
        assertFalse(vm.state.value.loading)
        gate.countDown()
        ui.waitForIdle()
        assertNull(vm.state.value.current)
        assertTrue(vm.state.value.messages.isEmpty())
    }
}
