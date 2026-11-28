package app.lattice

import android.app.Instrumentation
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.*
import app.lattice.data.*
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import okhttp3.mockwebserver.*
import org.junit.*
import org.junit.Assert.*

/** Isolated Application/DataStore/Room and GET-only loopback. No production settings are opened. */
class MessagePolishReadTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private var store = ViewModelStore()
    private lateinit var app: Phase7LoadingApplication
    private lateinit var vm: ChatViewModel
    private lateinit var server: MockWebServer
    private lateinit var profile: ServerProfile
    @Volatile private var updated = 100L
    @Volatile private var title = "Synthetic conversation"
    @Volatile private var rows = listOf(message("old",50,90,"Old answer"))
    @Volatile private var deleted = false
    @Volatile private var running = false
    @Volatile private var offline = false
    private class SnapshotGate {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
    }
    private val nextSnapshot = AtomicReference<SnapshotGate?>()
    private val gates = mutableListOf<SnapshotGate>()
    private val messageReads = AtomicInteger()
    private val mutations = AtomicInteger()
    private fun message(id: String,time: Long,end: Long,text: String,role: String = "assistant") = obj("id" to id.j(),"type" to role.j(),
        "text" to text.j(),"content" to JsonArray(listOf(obj("type" to "text".j(),"text" to text.j()))),
        "time" to obj("created" to JsonPrimitive(time),"completed" to JsonPrimitive(end)))
    private fun detail() = obj("id" to "a".j(),"title" to title.j(),"time" to obj("updated" to JsonPrimitive(updated)))
    private fun waitFor(check: () -> Boolean) = ui.waitUntil(15_000,check)
    private fun makeVm() { ui.runOnIdle { vm = ViewModelProvider(store,object: ViewModelProvider.Factory {
        override fun <T: ViewModel> create(modelClass: Class<T>): T { @Suppress("UNCHECKED_CAST") return ChatViewModel(app) as T }
    })[ChatViewModel::class.java] }; waitFor { vm.state.value.ready } }
    private fun connect(p: ServerProfile = profile) {
        ui.runOnIdle { vm.selectProfile(p) }
        waitFor { vm.state.value.profile?.id == p.id && vm.state.value.connected && !vm.state.value.loading && !vm.state.value.historyLoading && (deleted || vm.state.value.sessions.isNotEmpty()) }
    }
    private fun refresh() { lateinit var job: Job; ui.runOnIdle { job = vm.refreshNow() }; waitFor { job.isCompleted && !vm.state.value.historyLoading } }
    private fun reply() { rows = rows + message("new",110,120,"New assistant answer"); updated = 120 }
    private fun unread() = "a" in vm.state.value.unreadSessions
    private fun open() { ui.runOnIdle { vm.openSession(vm.state.value.sessions.single()) }; waitFor { !vm.state.value.loading && vm.state.value.messages.isNotEmpty() } }
    @Before fun setup() {
        assertEquals("app.lattice.debug",ui.activity.packageName)
        ui.setContent { }
        app = Instrumentation.newApplication(Phase7LoadingApplication::class.java,ui.activity) as Phase7LoadingApplication
        server = MockWebServer().apply { dispatcher = object: Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if(request.method != "GET") { mutations.incrementAndGet(); return MockResponse().setResponseCode(405) }
                if(offline) return MockResponse().setResponseCode(503)
                val path = request.requestUrl!!.encodedPath
                if(path.contains("event")) return MockResponse().setHeader("Content-Type","text/event-stream").setBody(": synthetic keepalive\n\n")
                if(deleted && (path == "/api/session/a" || path.startsWith("/api/session/a/"))) return MockResponse().setResponseCode(404)
                val value = when(path) {
                    "/api/info" -> """{"version":"2.4.0"}"""
                    "/openapi.json" -> """{"paths":{"/api/session":{}}}"""
                    "/api/session" -> if(deleted) "[]" else JsonArray(listOf(detail())).toString()
                    "/api/session/a" -> detail().toString()
                    "/api/session/a/message" -> {
                        messageReads.incrementAndGet()
                        val captured = JsonArray(rows).toString()
                        nextSnapshot.getAndSet(null)?.let { gate -> gate.entered.countDown(); gate.release.await(20,TimeUnit.SECONDS) }
                        captured
                    }
                    "/api/session/active" -> if(running) """{"a":{}}""" else "{}"
                    else -> "[]"
                }
                return MockResponse().setHeader("Content-Type","application/json").setBody(value)
            }
        }; start() }
        profile = ServerProfile(id = "message-polish",url = server.url("/").toString(),allowLocalHttp = true)
        makeVm(); connect()
        waitFor { runBlocking { app.settings.string("deviceReads.${LocalCache.scope(profile)}").isNotBlank() } }
    }
    @After fun cleanup() {
        gates.forEach { it.release.countDown() }
        if(::vm.isInitialized) ui.runOnIdle { vm.foreground(false); store.clear() }
        if(::server.isInitialized) server.shutdown()
        if(::app.isInitialized) {
            runBlocking { app.cleanupScope.coroutineContext[Job]!!.children.toList().joinAll() }
            app.fixtureDatabase.close(); app.cleanupScope.cancel()
            runBlocking { app.fixtureScope.coroutineContext[Job]!!.cancelAndJoin() }
            app.fixtureRoot.walkBottomUp().forEach { it.delete() }
        }
        assertEquals("Read tracking must never mutate server state",0,mutations.get())
    }
    @Test fun existingHistoryStartsQuietAndDoesNotFetchEveryConversation() {
        assertFalse(unread()); assertEquals(0,messageReads.get())
        title = "Renamed elsewhere"; updated = 105; refresh()
        waitFor { messageReads.get() > 0 }; ui.waitForIdle()
        assertFalse(unread())
    }
    private fun coldLaunch() {
        ui.runOnIdle { vm.foreground(false); store.clear(); store = ViewModelStore() }
        makeVm()
        waitFor { vm.state.value.profile?.id == profile.id && !vm.state.value.loading && !vm.state.value.connecting && !vm.state.value.historyLoading }
    }
    @Test fun coldLaunchStartsNewAndHistoryStillRestoresItsOwnDraftOnDemand() {
        open(); ui.runOnIdle { vm.draft("Saved conversation draft") }
        val scope = LocalCache.scope(profile)
        waitFor { runBlocking { app.settings.string("draft.$scope.a") == "Saved conversation draft" } }
        coldLaunch()
        assertNull(vm.state.value.current); assertTrue(vm.state.value.messages.isEmpty())
        assertNotEquals("Saved conversation draft",vm.state.value.draft)
        assertEquals("",runBlocking { app.settings.string("session.$scope") })
        assertTrue(runBlocking { app.cache.messages(scope,"a").isNotEmpty() })
        open(); waitFor { vm.state.value.draft == "Saved conversation draft" }
    }
    @Test fun coldLaunchRestoresOnlyTheSeparateUnsentNewChatDraft() {
        ui.runOnIdle { vm.draft("Separate new-chat draft") }
        open(); ui.runOnIdle { vm.draft("History-only draft") }
        val scope = LocalCache.scope(profile)
        waitFor { runBlocking { app.settings.string("draft.$scope.a") == "History-only draft" } }
        coldLaunch()
        assertNull(vm.state.value.current); assertTrue(vm.state.value.messages.isEmpty())
        assertEquals("Separate new-chat draft",vm.state.value.draft)
        open(); waitFor { vm.state.value.draft == "History-only draft" }
    }
    @Test fun offlineColdLaunchAndReconnectDoNotResurrectThePreviousSession() {
        open(); offline = true
        coldLaunch()
        assertFalse(vm.state.value.connected); assertNull(vm.state.value.current)
        assertTrue(vm.state.value.messages.isEmpty()); assertEquals("a",vm.state.value.sessions.single().id)
        offline = false
        ui.runOnIdle { vm.reconnect() }
        waitFor { vm.state.value.connected && !vm.state.value.loading && !vm.state.value.connecting }
        assertNull(vm.state.value.current); assertTrue(vm.state.value.messages.isEmpty())
        open(); assertEquals("a",vm.state.value.current?.id)
    }
    @Test fun coldLaunchWithoutCachedMessagesStillLeavesHistoryUnopened() {
        open(); ui.runOnIdle { vm.cacheEnabled(false) }
        waitFor { !vm.state.value.cacheEnabled }
        coldLaunch()
        assertNull(vm.state.value.current); assertTrue(vm.state.value.messages.isEmpty())
        open(); assertEquals("Old answer",vm.state.value.messages.single().text)
    }
    @Test fun offscreenReplyIsUnreadAndOpeningAloneDoesNotClearIt() {
        reply(); refresh(); waitFor(::unread)
        open(); assertTrue(unread())
        ui.runOnIdle { vm.foreground(true); vm.readVisibleMessages(vm.state.value) }
        waitFor { !unread() }
        refresh(); assertFalse(unread())
    }
    @Test fun backgroundCurrentConversationRemainsUnreadUntilForegroundDisplay() {
        open(); ui.runOnIdle { vm.foreground(false) }
        reply(); refresh(); waitFor(::unread)
        ui.runOnIdle { vm.readVisibleMessages(vm.state.value) }; assertTrue(unread())
        ui.runOnIdle { vm.foreground(true); vm.readVisibleMessages(vm.state.value) }
        waitFor { !unread() }
    }
    @Test fun unreadPersistsAcrossViewModelRecreationAndIsProfileScoped() {
        reply(); refresh(); waitFor(::unread)
        val key = "deviceReads.${LocalCache.scope(profile)}"
        waitFor { runBlocking { app.settings.string(key) }.let { wireJson.decodeFromString(DeviceReadLedger.serializer(),it).unread.contains("a") } }
        ui.runOnIdle { store.clear(); store = ViewModelStore() }
        makeVm(); connect(); assertTrue(unread())
        connect(profile.copy(id = "other-device-local-profile")); assertFalse(unread())
        connect(); assertTrue(unread())
    }
    @Test fun staleRenderedSnapshotCannotReadNewerReplyOrDifferentNavigation() {
        open(); val old = vm.state.value
        reply(); refresh(); waitFor(::unread)
        ui.runOnIdle { vm.foreground(true); vm.readVisibleMessages(old) }; assertTrue(unread())
        val latest = vm.state.value
        ui.runOnIdle { vm.newChat(); vm.readVisibleMessages(latest) }; assertTrue(unread())
        open(); ui.runOnIdle { vm.readVisibleMessages(vm.state.value) }; waitFor { !unread() }
    }
    @Test fun ownUserMessageAndMetadataOnlyChangesDoNotCreateDots() {
        rows = rows + message("own",110,0,"My own prompt","user"); updated = 115; refresh()
        waitFor { messageReads.get() > 0 }; ui.waitForIdle(); assertFalse(unread())
        title = "Another title"; updated = 120; refresh(); ui.waitForIdle(); assertFalse(unread())
    }
    @Test fun deletingUnreadConversationRemovesItsLocalStateWithoutAWrite() {
        reply(); refresh(); waitFor(::unread)
        open(); deleted = true; refresh()
        waitFor { vm.state.value.current == null && !unread() }
        assertTrue(vm.state.value.messages.isEmpty())
    }
    @Test fun staleBackgroundSnapshotCannotRelightANewerDisplayedReply() {
        val gate = SnapshotGate().also { gates += it; nextSnapshot.set(it) }
        reply(); refresh(); waitFor { gate.entered.count == 0L }
        rows = listOf(message("old",50,90,"Old answer"),message("new",110,130,"Corrected latest answer")); updated = 130
        open(); waitFor(::unread)
        ui.runOnIdle { vm.foreground(true); vm.readVisibleMessages(vm.state.value) }
        waitFor { !unread() }
        gate.release.countDown()
        runBlocking { delay(350) }; ui.waitForIdle()
        assertFalse("Revoked background snapshot must not reintroduce an older fingerprint",unread())
    }
    @Test fun switchingProfilesRevokesAnInFlightUnreadLookup() {
        val gate = SnapshotGate().also { gates += it; nextSnapshot.set(it) }
        reply(); refresh(); waitFor { gate.entered.count == 0L }
        connect(profile.copy(id = "isolated-racing-profile")); assertFalse(unread())
        gate.release.countDown()
        runBlocking { delay(350) }; ui.waitForIdle()
        assertFalse(unread())
    }
    @Test fun busyConversationCannotAcknowledgeAReplyBeforeCompletion() {
        reply(); running = true; refresh(); waitFor(::unread); open()
        waitFor { vm.state.value.busy }
        ui.runOnIdle { vm.foreground(true); vm.readVisibleMessages(vm.state.value) }; assertTrue(unread())
        running = false; refresh(); waitFor { !vm.state.value.busy }
        ui.runOnIdle { vm.readVisibleMessages(vm.state.value) }; waitFor { !unread() }
    }
    @Test fun sameIdCorrectionRequiresTheExactCorrectedRenderedVersion() {
        reply(); refresh(); waitFor(::unread); open()
        val displayed = vm.state.value
        ui.runOnIdle { vm.foreground(true); vm.readVisibleMessages(displayed) }; waitFor { !unread() }
        rows = listOf(message("old",50,90,"Old answer"),message("new",110,140,"Corrected answer")); updated = 140
        refresh(); waitFor(::unread)
        ui.runOnIdle { vm.readVisibleMessages(displayed) }; assertTrue(unread())
        ui.runOnIdle { vm.readVisibleMessages(vm.state.value) }; waitFor { !unread() }
    }
    @Test fun immediateRecreationDrainsTheApplicationScopedReadWriteChain() {
        reply(); refresh(); waitFor(::unread); open()
        ui.runOnIdle {
            vm.foreground(true); vm.readVisibleMessages(vm.state.value)
            store.clear(); store = ViewModelStore()
        }
        makeVm(); connect(); assertFalse(unread())
    }
}
