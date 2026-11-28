package app.lattice

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.lattice.data.*
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** HTTP and SSE from the isolated loopback server; no production connection. */
@RunWith(AndroidJUnit4::class)
class Phase5SyncTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val store = ViewModelStore()
    private lateinit var vm: ChatViewModel
    private lateinit var app: LatticeApplication
    private val profile = ServerProfile(id = "phase5-sync-${UUID.randomUUID()}",name = "Phase5 sync · synthetic",url = "http://10.0.2.2:4103",allowLocalHttp = true)
    private val sid = "ses_fixture_000"
    private val client get() = OpenCodeApi(profile)
    private fun control(path: String,value: JsonObject = obj()) = runBlocking { client.call("/test/$path","POST",value,scoped = false) }
    private fun metrics() = runBlocking { client.call("/test/metrics",scoped = false).o() }
    private fun waitFor(check: () -> Boolean) = ui.waitUntil(25_000,check)
    private fun refresh(): Job { var job: Job? = null; ui.runOnIdle { job = vm.refreshNow() }; return job!! }
    private fun event(type: String,data: JsonObject = obj("sessionID" to sid.j()),id: String = UUID.randomUUID().toString()) = obj("id" to id.j(),"type" to type.j(),"data" to data)
    private fun update(vararg fields: Pair<String,JsonElement>,events: List<JsonObject> = emptyList()) = control("update",obj("sessionID" to sid.j(),*fields,"events" to JsonArray(events)))
    private fun hold(path: String) = control("config",obj("holdRead" to path.j()))
    private fun observeHistoryIndicators(): Pair<Job,List<String>> {
        val shown = java.util.concurrent.CopyOnWriteArrayList<String>()
        var observer: Job? = null
        ui.runOnIdle { observer = CoroutineScope(Dispatchers.Main.immediate).launch(start = CoroutineStart.UNDISPATCHED) {
            vm.state.collect { if(it.historyLoading || it.historyRefreshing) shown += "loading=${it.historyLoading},refreshing=${it.historyRefreshing}" }
        } }
        return observer!! to shown
    }
    @Before fun setup() {
        assertEquals("app.lattice.debug",ui.activity.packageName)
        control("reset"); ui.setContent { }
        app = ui.activity.application as LatticeApplication
        runBlocking { app.settings.put("cache","true") }
        ui.runOnIdle {
            vm = ViewModelProvider(store,object: ViewModelProvider.Factory {
                override fun <T: ViewModel> create(modelClass: Class<T>): T { @Suppress("UNCHECKED_CAST") return ChatViewModel(app) as T }
            })[ChatViewModel::class.java]
        }
        waitFor { vm.state.value.ready }
        ui.runOnIdle { vm.foreground(true); vm.selectProfile(profile,true) }
        waitFor { vm.state.value.profile?.id == profile.id && vm.state.value.connected && !vm.state.value.loading && vm.state.value.sessions.any { it.id == sid } && metrics()["eventClients"].n() > 0 }
        ui.runOnIdle { vm.openSession(vm.state.value.sessions.single { it.id == sid }) }
        waitFor { vm.state.value.messages.size == 2 && !vm.state.value.loading }
        val settled = refresh(); waitFor { settled.isCompleted && !vm.state.value.historyLoading }
        assertNull(vm.state.value.error)
        ui.runOnIdle { vm.draft("P5 unsent draft must not change") }
    }
    @After fun cleanup() {
        control("release-snapshot")
        if(::vm.isInitialized) ui.runOnIdle { vm.foreground(false); store.clear() }
    }
    @Test fun staleCollectionCannotEraseNewOtherClientMessageOrUpdatedFiles() {
        control("config",obj("holdSnapshot" to JsonPrimitive(true)))
        val old = refresh(); waitFor { metrics()["pendingSnapshots"].n() == 1L }
        val file = obj("mime" to "image/png".j(),"data" to "YQ==".j(),"source" to obj("uri" to "file:///pc/private.png".j()))
        val message = obj("id" to "msg_pc_new".j(),"type" to "user".j(),"text" to "P5 PC-origin image".j(),"time" to obj("created" to JsonPrimitive(System.currentTimeMillis())),"files" to JsonArray(listOf(file)))
        val delivered = event("session.inbox.delivered",obj("sessionID" to sid.j(),"inboxID" to "msg_pc_new".j()),"p5-duplicate-inbox")
        update("message" to message,events = listOf(delivered,delivered,event("message.files.updated",obj("sessionID" to sid.j(),"messageID" to "msg_pc_new".j()))))
        waitFor { vm.state.value.messages.any { it.id == "msg_pc_new" && it.files.size == 1 } }
        control("release-snapshot"); waitFor { old.isCompleted }
        assertEquals(1,vm.state.value.messages.count { it.id == "msg_pc_new" })
        assertEquals("data:image/png;base64,YQ==",vm.state.value.messages.single { it.id == "msg_pc_new" }.files.single().uri)
        assertEquals("P5 unsent draft must not change",vm.state.value.draft)
        assertEquals(0L,metrics()["promptRequests"].n())
    }
    @Test fun independentlyHeldFormsCannotOverwriteNewNestedFormEvent() {
        hold("/api/session/$sid/form"); val old = refresh(); waitFor { metrics()["pendingSnapshots"].n() == 1L }
        val form = obj("id" to "form_pc".j(),"sessionID" to sid.j(),"title" to "P5 newer form".j(),"fields" to JsonArray(emptyList()))
        update("forms" to JsonArray(listOf(form)),events = listOf(event("form.created",obj("form" to form))))
        waitFor { vm.state.value.forms.any { it.id == "form_pc" } }
        control("release-snapshot"); waitFor { old.isCompleted }
        assertEquals(listOf("form_pc"),vm.state.value.forms.map { it.id }); assertEquals("P5 unsent draft must not change",vm.state.value.draft)
    }
    @Test fun independentlyHeldApprovalsCannotResurrectSettledRequest() {
        assertTrue(vm.state.value.approvals.isNotEmpty())
        hold("/api/permission/request"); val old = refresh(); waitFor { metrics()["pendingSnapshots"].n() == 1L }
        update("approvals" to JsonArray(emptyList()),events = listOf(event("permission.replied")))
        waitFor { vm.state.value.approvals.isEmpty() }
        control("release-snapshot"); waitFor { old.isCompleted }
        assertTrue(vm.state.value.approvals.isEmpty()); assertEquals(sid,vm.state.value.current?.id)
    }
    @Test fun independentlyHeldSessionDetailCannotRollBackNewTitle() {
        hold("/api/session/$sid"); val old = refresh(); waitFor { metrics()["pendingSnapshots"].n() == 1L }
        update("title" to "P5 renamed on other client".j(),events = listOf(event("session.renamed")))
        waitFor { vm.state.value.current?.title == "P5 renamed on other client" }
        control("release-snapshot"); waitFor { old.isCompleted }
        assertEquals("P5 renamed on other client",vm.state.value.current?.title)
        assertEquals("P5 renamed on other client",vm.state.value.sessions.single { it.id == sid }.title)
    }
    @Test fun remoteDeletionRevokesHeldSnapshotAndCannotResurrectConversation() {
        control("config",obj("holdSnapshot" to JsonPrimitive(true)))
        val old = refresh(); waitFor { metrics()["pendingSnapshots"].n() == 1L }
        runBlocking { client.apply { connect() }.delete(sid) }
        waitFor { vm.state.value.current == null && vm.state.value.sessions.none { it.id == sid } }
        ui.runOnIdle { vm.draft("P5 new owner after deletion") }
        control("release-snapshot"); waitFor { old.isCompleted }
        assertNull(vm.state.value.current); assertTrue(vm.state.value.messages.isEmpty()); assertEquals("P5 new owner after deletion",vm.state.value.draft)
    }
    @Test fun reconnectReconcilesMissedTurnWithoutReplayOrLosingDraft() {
        control("drop",obj("seconds" to JsonPrimitive(1)))
        control("mutate",obj("sessionID" to sid.j()))
        waitFor { vm.state.value.connected && vm.state.value.messages.any { it.id == "msg_missed_answer" } }
        assertEquals("Changed while disconnected",vm.state.value.current?.title)
        assertEquals(1,vm.state.value.messages.count { it.id == "msg_missed_user" })
        assertEquals("P5 unsent draft must not change",vm.state.value.draft); assertEquals(0L,metrics()["promptRequests"].n())
    }
    @Test fun healthyTokenBurstDoesNotReloadConversationPerToken() {
        val before = metrics()
        val tokens = (1..120).map { event("session.text.delta",obj("sessionID" to sid.j(),"assistantMessageID" to "msg_live_p5".j(),"ordinal" to JsonPrimitive(0),"delta" to "x".j())) }
        update(events = tokens)
        waitFor { vm.state.value.messages.any { it.id == "msg_live_p5" && it.text.length == 120 } }
        val after = metrics()
        assertEquals(before["messageReads"].n(),after["messageReads"].n())
        assertEquals(before["targetedMessageReads"].n(),after["targetedMessageReads"].n())
        assertEquals("P5 unsent draft must not change",vm.state.value.draft)
    }
    @Test fun sidebarRefreshRequestsCoalesceAndDoNotReadConversation() {
        hold("/api/session"); val before = metrics()
        ui.runOnIdle { vm.refreshHistory() }; waitFor { metrics()["pendingSnapshots"].n() == 1L }
        ui.runOnIdle { repeat(25) { vm.refreshHistory() } }
        control("release-snapshot"); waitFor { !vm.state.value.historyLoading && metrics()["historyReads"].n() >= before["historyReads"].n() + 2 }
        assertEquals(before["historyReads"].n() + 2,metrics()["historyReads"].n())
        assertEquals(before["messageReads"].n(),metrics()["messageReads"].n())
        assertEquals("P5 unsent draft must not change",vm.state.value.draft); assertEquals(sid,vm.state.value.current?.id)
    }
    @Test fun anotherMessageEventDuringHeldTargetedReadCannotLoseTheFirstMessage() {
        val a = obj("id" to "msg_target_a".j(),"type" to "user".j(),"text" to "P5 first other-client message".j(),"time" to obj("created" to JsonPrimitive(System.currentTimeMillis())))
        val b = obj("id" to "msg_target_b".j(),"type" to "user".j(),"text" to "P5 second other-client message".j(),"time" to obj("created" to JsonPrimitive(System.currentTimeMillis()+1)))
        hold("/api/session/$sid/message/msg_target_a")
        update("message" to a,events = listOf(event("session.inbox.delivered",obj("sessionID" to sid.j(),"inboxID" to "msg_target_a".j()))))
        waitFor { metrics()["pendingSnapshots"].n() == 1L }
        update("message" to b,events = listOf(event("session.inbox.delivered",obj("sessionID" to sid.j(),"inboxID" to "msg_target_b".j()))))
        control("release-snapshot")
        waitFor { vm.state.value.messages.any { it.id == "msg_target_a" } && vm.state.value.messages.any { it.id == "msg_target_b" } }
        assertEquals(1,vm.state.value.messages.count { it.id == "msg_target_a" })
        assertEquals(1,vm.state.value.messages.count { it.id == "msg_target_b" })
        assertEquals("P5 unsent draft must not change",vm.state.value.draft)
    }
    @Test fun staleSearchResponseCannotReplaceNewerQueryOrItsCursor() {
        hold("/api/session")
        ui.runOnIdle { vm.searchHistory("Conversation 02") }
        waitFor { metrics()["pendingSnapshots"].n() == 1L }
        ui.runOnIdle { vm.searchHistory("Conversation 03") }
        waitFor { !vm.state.value.historyLoading && vm.state.value.sessions.isNotEmpty() }
        val expected = vm.state.value.sessions.map { it.id }; val cursor = vm.state.value.historyCursor
        assertTrue(vm.state.value.sessions.all { it.title.contains("Conversation 03",ignoreCase = true) })
        control("release-snapshot")
        val settled = refresh(); waitFor { settled.isCompleted && !vm.state.value.historyLoading }
        assertEquals("Conversation 03",vm.state.value.historyQuery)
        assertEquals(expected,vm.state.value.sessions.map { it.id }); assertEquals(cursor,vm.state.value.historyCursor)
        assertEquals("P5 unsent draft must not change",vm.state.value.draft)
    }
    @Test fun contentSearchMembershipTracksOtherClientEditsWithoutTitleFiltering() {
        ui.runOnIdle { vm.searchHistory("P5 content-only needle") }
        waitFor { !vm.state.value.historyLoading && metrics()["historyReads"].n() > 1 }
        val message = obj("id" to "msg_search".j(),"type" to "user".j(),"text" to "P5 content-only needle".j(),"time" to obj("created" to JsonPrimitive(System.currentTimeMillis())))
        update("message" to message,events = listOf(event("session.inbox.delivered",obj("sessionID" to sid.j(),"inboxID" to "msg_search".j()))))
        waitFor { vm.state.value.sessions.any { it.id == sid } }
        assertFalse(vm.state.value.sessions.single { it.id == sid }.title.contains("P5 content-only needle"))
        update("message" to JsonObject(message + ("text" to "needle removed".j())),events = listOf(event("message.updated",obj("sessionID" to sid.j(),"messageID" to "msg_search".j()))))
        waitFor { !vm.state.value.historyLoading && vm.state.value.sessions.none { it.id == sid } }
        assertEquals(sid,vm.state.value.current?.id); assertEquals("P5 unsent draft must not change",vm.state.value.draft)
    }
    @Test fun loadedHistoryWindowAndOffPagePinSurviveRefreshWithoutEagerFullHistory() {
        val count = vm.state.value.sessions.size; assertTrue(vm.state.value.historyCursor.isNotBlank())
        ui.runOnIdle { vm.moreHistory() }; waitFor { !vm.state.value.historyLoading && vm.state.value.sessions.size > count }
        val loaded = vm.state.value.sessions.map { it.id }; val cursor = vm.state.value.historyCursor
        ui.runOnIdle { vm.refreshHistory() }; waitFor { !vm.state.value.historyLoading }
        assertEquals(loaded,vm.state.value.sessions.map { it.id }); assertEquals(cursor,vm.state.value.historyCursor)
        val offPage = runBlocking { client.apply { connect() }.session("ses_fixture_179") }
        var pin: Job? = null; ui.runOnIdle { pin = vm.pin(offPage) }; waitFor { pin!!.isCompleted }
        val before = metrics()["historyReads"].n()
        ui.runOnIdle { vm.refreshHistory() }; waitFor { !vm.state.value.historyLoading && vm.state.value.sessions.any { it.id == offPage.id } }
        assertEquals(before+2,metrics()["historyReads"].n())
        assertTrue(vm.state.value.pinned.contains(offPage.id))
        assertEquals(loaded.toSet()+offPage.id,vm.state.value.sessions.map { it.id }.toSet())
        assertEquals(sid,vm.state.value.current?.id); assertEquals("P5 unsent draft must not change",vm.state.value.draft)
    }
    @Test fun localRenameRevokesHeldDetailEvenWithoutAnEventSubscription() {
        ui.runOnIdle { vm.foreground(false) }
        hold("/api/session/$sid"); val old = refresh(); waitFor { metrics()["pendingSnapshots"].n() == 1L }
        var renamed: Job? = null
        ui.runOnIdle { renamed = vm.rename(vm.state.value.current!!,"P5 local rename while disconnected") }
        waitFor { vm.state.value.current?.title == "P5 local rename while disconnected" }
        control("release-snapshot"); waitFor { old.isCompleted && renamed!!.isCompleted && !vm.state.value.historyLoading }
        assertEquals("P5 local rename while disconnected",vm.state.value.current?.title)
        assertEquals("P5 local rename while disconnected",vm.state.value.sessions.single { it.id == sid }.title)
        assertEquals("P5 unsent draft must not change",vm.state.value.draft)
    }
    @Test fun localArchiveCannotResurrectHeldHistoryWithoutEvents() {
        ui.runOnIdle { vm.foreground(false) }
        hold("/api/session"); ui.runOnIdle { vm.refreshHistory() }
        waitFor { metrics()["pendingSnapshots"].n() == 1L }
        var archived: Job? = null
        ui.runOnIdle { archived = vm.archive(vm.state.value.current!!) }
        waitFor { vm.state.value.current == null && vm.state.value.sessions.none { it.id == sid } }
        control("release-snapshot"); waitFor { archived!!.isCompleted && !vm.state.value.historyLoading }
        assertTrue(vm.state.value.sessions.none { it.id == sid })
        assertTrue(runBlocking { client.apply { connect() }.session(sid) }.archived)
        assertEquals(0L,metrics()["promptRequests"].n())
    }
    @Test fun localDeleteCannotResurrectHeldHistoryWithoutEvents() {
        ui.runOnIdle { vm.foreground(false) }
        hold("/api/session"); ui.runOnIdle { vm.refreshHistory() }
        waitFor { metrics()["pendingSnapshots"].n() == 1L }
        var deleted: Job? = null
        ui.runOnIdle { deleted = vm.delete(vm.state.value.current!!) }
        waitFor { vm.state.value.current == null && vm.state.value.sessions.none { it.id == sid } }
        control("release-snapshot"); waitFor { deleted!!.isCompleted && !vm.state.value.historyLoading }
        assertTrue(vm.state.value.sessions.none { it.id == sid }); assertTrue(vm.state.value.messages.isEmpty())
        assertEquals(0L,metrics()["promptRequests"].n())
    }
    @Test fun localDeletionRefreshesHistorySilentlyWithoutEvents() {
        ui.runOnIdle { vm.foreground(false) }
        val (observer,shown) = observeHistoryIndicators()
        try {
            hold("/api/session")
            var deleted: Job? = null; ui.runOnIdle { deleted = vm.delete(vm.state.value.current!!) }
            waitFor { deleted!!.isCompleted && vm.state.value.current == null && metrics()["pendingSnapshots"].n() == 1L }
            assertFalse(vm.state.value.historyLoading); assertFalse(vm.state.value.historyRefreshing)
            control("release-snapshot"); waitFor { metrics()["pendingSnapshots"].n() == 0L }
            assertTrue("Deletion must not animate history: $shown",shown.isEmpty())
            assertTrue(vm.state.value.sessions.none { it.id == sid }); assertTrue(vm.state.value.connected)
        } finally { observer.cancel() }
    }
    @Test fun remoteDeletionReconcilesWithoutARefreshAnimation() {
        val (observer,shown) = observeHistoryIndicators()
        try {
            hold("/api/session")
            runBlocking { client.apply { connect() }.delete(sid) }
            // A targeted 404 can remove the row without another list read. If a
            // background list read is scheduled, keep it held while checking UI state.
            waitFor { vm.state.value.current == null && vm.state.value.sessions.none { it.id == sid } }
            assertFalse(vm.state.value.historyLoading); assertFalse(vm.state.value.historyRefreshing)
            control("release-snapshot"); waitFor { metrics()["pendingSnapshots"].n() == 0L }
            assertTrue("SSE deletion must not animate history: $shown",shown.isEmpty())
            assertTrue(vm.state.value.sessions.none { it.id == sid })
        } finally { observer.cancel() }
    }
    @Test fun deletingLastVisibleRowIsSilentButExplicitPullStillShowsProgress() {
        ui.runOnIdle { vm.searchHistory("Designing a calmer workspace") }
        waitFor { !vm.state.value.historyLoading && vm.state.value.sessions.map { it.id } == listOf(sid) }
        ui.runOnIdle { vm.foreground(false) }
        val (observer,shown) = observeHistoryIndicators()
        try {
            hold("/api/session")
            var deleted: Job? = null; ui.runOnIdle { deleted = vm.delete(vm.state.value.current!!) }
            waitFor { deleted!!.isCompleted && vm.state.value.sessions.isEmpty() && metrics()["pendingSnapshots"].n() == 1L }
            assertFalse(vm.state.value.historyLoading); assertFalse(vm.state.value.historyRefreshing)
            control("release-snapshot"); waitFor { metrics()["pendingSnapshots"].n() == 0L }
            assertTrue("Empty history after deletion must stay silent: $shown",shown.isEmpty())
        } finally { observer.cancel() }
        hold("/api/session"); ui.runOnIdle { vm.refreshHistory() }
        waitFor { metrics()["pendingSnapshots"].n() == 1L }
        assertTrue(vm.state.value.historyRefreshing); assertTrue(vm.state.value.historyLoading)
        control("release-snapshot"); waitFor { !vm.state.value.historyRefreshing && !vm.state.value.historyLoading }
        assertTrue(vm.state.value.sessions.isEmpty())
    }
    @Test fun explicitPullDuringSilentDeletionReadKeepsProgressThroughQueuedRead() {
        ui.runOnIdle { vm.foreground(false) }
        hold("/api/session")
        var deleted: Job? = null; ui.runOnIdle { deleted = vm.delete(vm.state.value.current!!) }
        waitFor { deleted!!.isCompleted && vm.state.value.current == null && metrics()["pendingSnapshots"].n() == 1L }
        assertFalse(vm.state.value.historyLoading); assertFalse(vm.state.value.historyRefreshing)
        val readsBeforePull = metrics()["historyReads"].n()
        ui.runOnIdle { vm.refreshHistory() }
        assertTrue(vm.state.value.historyLoading); assertTrue(vm.state.value.historyRefreshing)
        // Hold the replacement as well, so completion of the silent read cannot
        // hide the user's progress indicator before the requested refresh ends.
        hold("/api/session"); control("release-snapshot")
        waitFor { metrics()["historyReads"].n() > readsBeforePull && metrics()["pendingSnapshots"].n() == 1L }
        assertTrue(vm.state.value.historyLoading); assertTrue(vm.state.value.historyRefreshing)
        control("release-snapshot")
        waitFor { !vm.state.value.historyLoading && !vm.state.value.historyRefreshing }
        assertTrue(vm.state.value.sessions.none { it.id == sid })
    }
    @Test fun pinDuringHeldHistoryReadIsIncludedByItsReplacementWindow() {
        val offPage = runBlocking { client.apply { connect() }.session("ses_fixture_179") }
        hold("/api/session"); ui.runOnIdle { vm.refreshHistory() }
        waitFor { metrics()["pendingSnapshots"].n() == 1L }
        var pinned: Job? = null; ui.runOnIdle { pinned = vm.pin(offPage) }; waitFor { pinned!!.isCompleted }
        control("release-snapshot")
        waitFor { !vm.state.value.historyLoading && vm.state.value.sessions.any { it.id == offPage.id } }
        assertTrue(offPage.id in vm.state.value.pinned)
        assertEquals(sid,vm.state.value.current?.id); assertEquals("P5 unsent draft must not change",vm.state.value.draft)
    }
}
