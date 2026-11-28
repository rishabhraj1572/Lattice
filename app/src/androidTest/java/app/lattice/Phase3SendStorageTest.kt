package app.lattice

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.lattice.data.*
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Inject failures only at the persistence boundary; all successful writes use the real DataStore. */
@RunWith(AndroidJUnit4::class)
class Phase3SendStorageTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val store = ViewModelStore()
    private lateinit var vm: ChatViewModel
    private lateinit var settings: Settings
    private lateinit var persistence: FaultPersistence
    private val profile = ServerProfile(id = "phase3-storage-${UUID.randomUUID()}",name = "Phase3 send storage · synthetic",url = "http://10.0.2.2:4103",allowLocalHttp = true)
    private val scope get() = LocalCache.scope(profile)
    private fun fixture() = OpenCodeApi(profile)
    private fun control(path: String,value: JsonObject = obj()) = runBlocking { fixture().call("/test/$path","POST",value,scoped = false) }
    private fun metrics() = runBlocking { fixture().call("/test/metrics",scoped = false).o() }
    private fun waitFor(check: () -> Boolean) = ui.waitUntil(20_000,check)
    private fun refresh() {
        var job: Job? = null
        ui.runOnIdle { job = vm.refreshNow() }
        waitFor { job!!.isCompleted }
    }
    @Before fun setup() {
        control("reset")
        ui.setContent { }
        settings = (ui.activity.application as LatticeApplication).settings
        persistence = FaultPersistence(SettingsSendPersistence(settings))
        ui.runOnIdle {
            vm = ViewModelProvider(store,object: ViewModelProvider.Factory {
                override fun <T: ViewModel> create(modelClass: Class<T>): T {
                    @Suppress("UNCHECKED_CAST")
                    return ChatViewModel(ui.activity.application,persistence) as T
                }
            })[ChatViewModel::class.java]
        }
        waitFor { vm.state.value.ready }
        ui.runOnIdle { vm.foreground(true); vm.selectProfile(profile,true) }
        waitFor { vm.state.value.profile?.id == profile.id && vm.state.value.connected && !vm.state.value.loading }
        assertTrue("Isolated debug test requires local content storage enabled",vm.state.value.cacheEnabled)
        ui.runOnIdle { vm.newChat(); vm.selectModel(vm.state.value.discovery.models.single()) }
    }
    @After fun cleanup() {
        if(::persistence.isInitialized) persistence.clearFaults()
        control("release-ack"); control("release")
        if(::vm.isInitialized) ui.runOnIdle { vm.foreground(false); store.clear() }
        if(::settings.isInitialized) runBlocking { settings.put("cache","true") }
    }
    private fun send(text: String) = ui.runOnIdle { vm.draft(text); vm.send() }
    private fun failed() = waitFor { !vm.state.value.sending && vm.state.value.error != null }

    @Test fun firstLedgerFailureLeavesOriginalDraftDurableAndDoesNotPost() {
        persistence.beforeDelivery = { throw IOException("synthetic first-ledger failure") }
        val text = "Synthetic original survives the first ledger failure"
        send(text); failed()
        assertEquals(text,vm.state.value.draft)
        assertTrue(vm.state.value.messages.none { it.text == text })
        assertTrue(vm.state.value.deliveries.isEmpty())
        assertEquals(text,runBlocking { settings.string("draft.$scope.new") })
        assertTrue(runBlocking { settings.deliveries(scope) }.isEmpty())
        assertEquals(0L,metrics()["promptRequests"].n())
    }
    @Test fun consumedDraftWriteFailureRestoresOriginalBeforeAnyPromptPost() {
        persistence.beforeDraft = { _,value -> if(value.isEmpty()) throw IOException("synthetic consumed-draft write failure") }
        val text = "Synthetic original survives a failed empty draft write"
        send(text); failed()
        assertEquals(text,vm.state.value.draft)
        assertEquals(text,runBlocking { settings.string("draft.$scope.new") })
        assertTrue(vm.state.value.deliveries.isEmpty())
        assertTrue(runBlocking { settings.deliveries(scope) }.isEmpty())
        assertTrue(vm.state.value.messages.none { it.text == text })
        assertEquals(0L,metrics()["promptRequests"].n())
    }
    @Test fun failedLedgerCleanupRetainsAnExplicitNotSentMarkerUntilReview() {
        control("config",obj("rejectModel" to JsonPrimitive(true)))
        val recoveryCalls = java.util.Collections.synchronizedList(mutableListOf<String>())
        persistence.beforeDraft = { key,value -> recoveryCalls += "draft:${key.substringAfterLast('.')}:empty=${value.isEmpty()}" }
        persistence.beforeDelivery = { recoveryCalls += "delivery:session=${it.sessionId.isNotEmpty()}:submitted=${it.submissionStarted}" }
        persistence.beforeSettle = { recoveryCalls += "settle"; throw IOException("synthetic recovery cleanup failure") }
        val text = "Synthetic restored text with a retained recovery record"
        send(text); failed()
        val record = vm.state.value.deliveries.single()
        assertFalse(record.submissionStarted); assertEquals("",record.acknowledgedId)
        assertEquals(text,vm.state.value.draft)
        assertTrue("Cleanup failure must remain explicit: ${vm.state.value.error}; persistence calls=$recoveryCalls",vm.state.value.error.orEmpty().contains("Recovery could not be saved"))
        assertEquals(0L,metrics()["promptRequests"].n())
        assertEquals(text,runBlocking { settings.string("draft.$scope.${vm.state.value.current!!.id}") })
        assertEquals(record.token,runBlocking { settings.deliveries(scope) }.single().token)
        persistence.clearFaults(); refresh()
        assertEquals(OutgoingMessages.FAILED,vm.state.value.messages.single { it.clientKey == record.token }.delivery)
        var review: Job? = null
        ui.runOnIdle { review = vm.reviewedDelivery(record.token) }
        waitFor { review!!.isCompleted }
        assertEquals(text,vm.state.value.draft)
        assertTrue(vm.state.value.deliveries.isEmpty()); assertTrue(runBlocking { settings.deliveries(scope) }.isEmpty())
    }
    @Test fun acknowledgmentWriteFailurePreservesExactIdentityAndNeverClaimsUncertainDelivery() {
        control("config",obj("ackMode" to "hold".j(),"holdPhases" to JsonArray(listOf("start".j()))))
        val text = "Synthetic acknowledged message with a local persistence failure"
        send(text)
        waitFor { metrics()["promptsAccepted"].n() == 1L }
        val key = vm.state.value.messages.single { it.text == text }.uiKey
        persistence.beforeDelivery = { if(it.acknowledgedId.isNotBlank()) throw IOException("synthetic acknowledged-ledger write failure") }
        ui.runOnIdle { vm.draft("Synthetic next draft remains editable") }
        control("release-ack"); failed()
        val record = vm.state.value.deliveries.single()
        val row = vm.state.value.messages.single { it.text == text }
        assertTrue(record.acknowledgedId.isNotBlank()); assertEquals(record.acknowledgedId,row.id)
        assertEquals(key,row.uiKey)
        assertTrue("Exact acknowledgment may await its history snapshot, but is never uncertain",row.delivery in setOf("",OutgoingMessages.CONFIRMING))
        assertEquals("Synthetic next draft remains editable",vm.state.value.draft)
        assertTrue(vm.state.value.error.orEmpty().contains("server acknowledged"))
        assertFalse(vm.state.value.error.orEmpty().contains("may be uncertain"))
        assertEquals(1L,metrics()["promptRequests"].n())
        persistence.clearFaults(); refresh()
        assertTrue(vm.state.value.deliveries.isEmpty()); assertTrue(runBlocking { settings.deliveries(scope) }.isEmpty())
        assertEquals(key,vm.state.value.messages.single { it.text == text }.uiKey)
        assertEquals("",vm.state.value.messages.single { it.text == text }.delivery)
    }
    @Test fun newerDraftWinsWhenTheFirstLedgerFailsAfterTypingContinues() {
        val started = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
        var first = true
        persistence.beforeDelivery = {
            if(first) { first = false; started.complete(Unit); release.await(); throw IOException("synthetic delayed first-ledger failure") }
        }
        val text = "Synthetic original retained separately from the next draft"
        send(text); waitFor { started.isCompleted }
        ui.runOnIdle { vm.draft("Synthetic newer draft owns the editor") }
        release.complete(Unit); failed()
        assertEquals("Synthetic newer draft owns the editor",vm.state.value.draft)
        val record = vm.state.value.deliveries.single()
        assertEquals(text,record.text); assertFalse(record.submissionStarted)
        assertEquals(OutgoingMessages.FAILED,vm.state.value.messages.single { it.clientKey == record.token }.delivery)
        assertEquals(text,runBlocking { settings.deliveries(scope) }.single().text)
        assertEquals(0L,metrics()["promptRequests"].n())
    }

    @Test fun disablingStorageWhileLedgerWriteIsPausedCannotRepersistPromptText() {
        val firstStarted = CompletableDeferred<Unit>(); val releaseFirst = CompletableDeferred<Unit>()
        val secondStarted = CompletableDeferred<Unit>(); val releaseSecond = CompletableDeferred<Unit>()
        var writes = 0
        persistence.beforeDelivery = {
            when(++writes) {
                1 -> { firstStarted.complete(Unit); releaseFirst.await() }
                2 -> { secondStarted.complete(Unit); releaseSecond.await() }
            }
        }
        try {
            send("Synthetic prompt must not return to disk after storage is disabled")
            waitFor { firstStarted.isCompleted }
            ui.runOnIdle { vm.cacheEnabled(false) }
            waitFor { !vm.state.value.cacheEnabled && runBlocking { settings.string("cache") } == "false" }
            // Await all operations that precede this clear, rather than assuming UI state means disk is cleared.
            var cleared: Job? = null
            ui.runOnIdle { cleared = vm.clearCache() }
            waitFor { cleared!!.isCompleted }
            assertTrue(runBlocking { settings.deliveries(scope) }.isEmpty())
            releaseFirst.complete(Unit)
            // The second persistence boundary proves the first real DataStore write has completed.
            waitFor { secondStarted.isCompleted }
            val saved = runBlocking { settings.deliveries(scope) }.single()
            assertEquals("A pre-disable write must not restore durable prompt text","",saved.text)
            assertEquals(0L,metrics()["promptRequests"].n())
        } finally {
            releaseFirst.complete(Unit); releaseSecond.complete(Unit)
        }
    }

    @Test fun disablingStorageBeforeSessionMigrationKeepsNextDraftMemoryOnly() {
        val migrationStarted = CompletableDeferred<Unit>(); val releaseMigration = CompletableDeferred<Unit>()
        val submissionStarted = CompletableDeferred<Unit>(); val releaseSubmission = CompletableDeferred<Unit>()
        var writes = 0; var targetId = ""
        persistence.beforeDelivery = { record ->
            when(++writes) {
                2 -> { targetId = record.sessionId; migrationStarted.complete(Unit); releaseMigration.await() }
                3 -> { submissionStarted.complete(Unit); releaseSubmission.await() }
            }
        }
        try {
            send("Synthetic submitted text has its own recovery ledger")
            waitFor { migrationStarted.isCompleted }
            val next = "Synthetic next draft must stay in memory after storage is disabled"
            ui.runOnIdle { vm.draft(next); vm.cacheEnabled(false) }
            waitFor { runBlocking { settings.string("cache") } == "false" }
            var cleared: Job? = null
            ui.runOnIdle { cleared = vm.clearCache() }
            waitFor { cleared!!.isCompleted }
            releaseMigration.complete(Unit)
            // Third boundary is reached only after session migration's draft flush completes.
            waitFor { submissionStarted.isCompleted }
            assertTrue(targetId.isNotBlank())
            assertEquals(next,vm.state.value.draft)
            assertEquals("The next draft must not be migrated back to disk","",runBlocking { settings.string("draft.$scope.$targetId") })
            assertEquals("",runBlocking { settings.string("draft.$scope.new") })
            assertEquals(0L,metrics()["promptRequests"].n())
        } finally {
            releaseMigration.complete(Unit); releaseSubmission.complete(Unit)
        }
    }

    @Test fun switchingProfileDuringPausedRecoveryWriteCannotSubmitOrMutateNewDraft() {
        val started = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
        val oldRecoverySettled = CompletableDeferred<Unit>()
        var first = true
        persistence.beforeDelivery = {
            if(first) { first = false; started.complete(Unit); release.await() }
        }
        persistence.beforeSettle = { oldRecoverySettled.complete(Unit) }
        try {
            val original = "Synthetic original remains owned by the first profile"
            send(original); waitFor { started.isCompleted }
            val other = profile.copy(id = "phase3-other-${UUID.randomUUID()}",name = "Phase3 other storage · synthetic")
            ui.runOnIdle { vm.selectProfile(other,true) }
            waitFor { vm.state.value.profile?.id == other.id && vm.state.value.connected && !vm.state.value.loading }
            ui.runOnIdle { vm.draft("Synthetic second profile owns this draft") }
            release.complete(Unit)
            waitFor { oldRecoverySettled.isCompleted && runBlocking { settings.string("draft.$scope.new") } == original && runBlocking { settings.deliveries(scope) }.isEmpty() }
            assertEquals(other.id,vm.state.value.profile?.id)
            assertEquals("Synthetic second profile owns this draft",vm.state.value.draft)
            assertFalse(vm.state.value.sending)
            assertTrue(vm.state.value.messages.isEmpty()); assertTrue(vm.state.value.deliveries.isEmpty())
            assertNull(vm.state.value.error)
            assertEquals(0L,metrics()["promptRequests"].n())
        } finally { release.complete(Unit) }
    }

    private class FaultPersistence(private val real: SendPersistence): SendPersistence {
        var beforeDraft: suspend (String,String) -> Unit = { _,_ -> }
        var beforeDelivery: suspend (DeliveryRecord) -> Unit = {}
        var beforeSettle: suspend (String) -> Unit = {}
        fun clearFaults() { beforeDraft = { _,_ -> }; beforeDelivery = {}; beforeSettle = {} }
        override suspend fun writeDraft(key: String,value: String) { beforeDraft(key,value); real.writeDraft(key,value) }
        override suspend fun delivery(scope: String,record: DeliveryRecord) { beforeDelivery(record); real.delivery(scope,record) }
        override suspend fun settleDelivery(scope: String,token: String) { beforeSettle(token); real.settleDelivery(scope,token) }
    }
}
