package app.lattice

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.lattice.data.*
import java.io.File
import java.net.URI
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Isolated debug UID and deterministic external fixture; never touches the production connection. */
@RunWith(AndroidJUnit4::class)
class Phase4SafetyTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private var store = ViewModelStore()
    private lateinit var vm: ChatViewModel
    private lateinit var app: LatticeApplication
    private lateinit var persistence: GatePersistence
    private val profile = ServerProfile(id = "phase4-safety-${UUID.randomUUID()}",name = "Phase4 safety · synthetic",url = "http://10.0.2.2:4103",allowLocalHttp = true)
    private val scope get() = LocalCache.scope(profile)
    private val api get() = OpenCodeApi(profile)
    private val first = Uri.parse("content://app.lattice.test.phase3files/first")
    private fun control(path: String,value: JsonObject = obj()) = runBlocking { api.call("/test/$path","POST",value,scoped = false) }
    private fun metrics() = runBlocking { api.call("/test/metrics",scoped = false).o() }
    private fun waitFor(check: () -> Boolean) = ui.waitUntil(25_000,check)
    private fun refresh() {
        var job: Job? = null; ui.runOnIdle { job = vm.refreshNow() }; waitFor { job!!.isCompleted }
    }
    private fun createVm() {
        ui.runOnIdle {
            vm = ViewModelProvider(store,object: ViewModelProvider.Factory {
                override fun <T: ViewModel> create(modelClass: Class<T>): T {
                    @Suppress("UNCHECKED_CAST")
                    return ChatViewModel(app,persistence) as T
                }
            })[ChatViewModel::class.java]
        }
        waitFor { vm.state.value.ready }
    }
    @Before fun setup() {
        assertEquals("These tests must never run over the production UID","app.lattice.debug",ui.activity.packageName)
        control("reset"); ui.setContent { }
        app = ui.activity.application as LatticeApplication
        runBlocking { app.settings.put("cache","true") }
        persistence = GatePersistence(SettingsSendPersistence(app.settings)); createVm()
        ui.runOnIdle { vm.foreground(true); vm.selectProfile(profile,true) }
        waitFor { vm.state.value.profile?.id == profile.id && vm.state.value.connected && !vm.state.value.loading }
        ui.runOnIdle { vm.newChat(); vm.selectModel(vm.state.value.discovery.models.single()) }
    }
    @After fun cleanup() {
        if(::persistence.isInitialized) { persistence.beforeDelivery = {}; persistence.beforeDraft = { _,_ -> } }
        control("release-ack"); control("release"); control("release-snapshot")
        if(::vm.isInitialized) ui.runOnIdle { vm.foreground(false); store.clear() }
        if(::app.isInitialized) runBlocking { app.settings.put("cache","true") }
    }
    private fun attach() {
        var job: Job? = null
        ui.runOnIdle { assertTrue(vm.beginAttachmentSelection()); job = vm.completeAttachmentSelection(listOf(first)) }
        waitFor { job!!.isCompleted }; assertEquals(1,vm.state.value.attachments.size)
    }
    private fun send(text: String) = ui.runOnIdle { vm.draft(text); vm.send() }
    private fun temporary(value: Boolean = true) {
        var job: Job? = null
        ui.runOnIdle { job = vm.setTemporary(value) }
        waitFor { job!!.isCompleted && !vm.state.value.privacyChanging }
        assertNull(vm.state.value.error); assertEquals(value,vm.state.value.temporary)
    }
    private fun restart() {
        ui.runOnIdle { vm.foreground(false); store.clear(); store = ViewModelStore() }
        createVm()
        waitFor { vm.state.value.profile?.id == profile.id && vm.state.value.connected && !vm.state.value.loading }
        ui.runOnIdle { vm.foreground(true) }
    }
    @Test fun cancellationBeforePostCompletesDurableRecoveryIncludingAttachments() {
        attach(); val file = vm.state.value.attachments.single()
        val started = CompletableDeferred<Unit>()
        persistence.beforeDelivery = { started.complete(Unit); awaitCancellation() }
        val text = "P4 synthetic cancellation before POST"
        send(text); waitFor { started.isCompleted }
        ui.runOnIdle { vm.cancelSubmission() }
        waitFor { !vm.state.value.sending && vm.state.value.error != null }
        assertEquals(text,vm.state.value.draft); assertEquals(listOf(file),vm.state.value.attachments)
        assertEquals(0L,metrics()["promptRequests"].n())
        assertEquals(text,runBlocking { app.settings.string("draft.$scope.new") })
        assertTrue(runBlocking { app.settings.deliveries(scope) }.isEmpty())
        assertEquals(listOf(file),AttachmentStore(app).load("$scope.new"))
    }
    @Test fun explicitPayloadRejectionRestoresWholeDraftAndFilesWithoutRetry() {
        attach(); val files = vm.state.value.attachments
        control("config",obj("ackMode" to "reject".j(),"rejectStatus" to JsonPrimitive(413)))
        val text = "P4 synthetic explicit rejection"; send(text)
        waitFor { !vm.state.value.sending && vm.state.value.error != null }
        assertEquals(text,vm.state.value.draft); assertEquals(files,vm.state.value.attachments)
        assertTrue(vm.state.value.error.orEmpty().contains("413"))
        assertTrue(vm.state.value.error.orEmpty().contains("Nothing was sent"))
        assertEquals(1L,metrics()["promptRequests"].n()); assertEquals(0L,metrics()["promptsAccepted"].n())
        assertTrue(runBlocking { app.settings.deliveries(scope) }.isEmpty())
        assertEquals(files,AttachmentStore(app).load("$scope.${vm.state.value.current!!.id}"))
    }
    @Test fun cancellationAfterPostKeepsNextDraftAndReconcilesExactIdWithoutReplay() {
        control("config",obj("ackMode" to "hold".j(),"holdPhases" to JsonArray(listOf("start".j()))))
        val text = "P4 synthetic cancellation after POST"; send(text)
        waitFor { metrics()["promptsAccepted"].n() == 1L }
        val id = vm.state.value.current!!.id
        val requested = runBlocking { app.settings.deliveries(scope) }.single().requestedId
        assertTrue(requested.startsWith("msg_"))
        ui.runOnIdle { vm.draft("P4 next draft remains owned"); vm.cancelSubmission() }
        waitFor { !vm.state.value.sending && vm.state.value.error != null }
        refresh()
        assertEquals("P4 next draft remains owned",vm.state.value.draft)
        val rows = runBlocking { api.apply { connect() }.messages(id) }
        assertEquals(1,rows.count { it.id == requested && it.text == text })
        assertEquals(1,vm.state.value.messages.count { it.id == requested && it.text == text })
        assertTrue(runBlocking { app.settings.deliveries(scope) }.isEmpty())
        assertEquals(1L,metrics()["promptRequests"].n())
    }
    @Test fun temporaryContentIsAbsentFromNormalDraftCacheAndDurableLedger() {
        val normal = "P5 current draft converts to temporary"
        ui.runOnIdle { vm.draft(normal) }; temporary(); attach()
        assertEquals(normal,vm.state.value.draft)
        control("config",obj("ackMode" to "hold".j(),"holdPhases" to JsonArray(listOf("start".j()))))
        val text = "P4 temporary private synthetic text"; send(text)
        waitFor { metrics()["promptsAccepted"].n() == 1L }
        val id = vm.state.value.current!!.id
        refresh()
        val saved = runBlocking { app.settings.deliveries(scope) }
        assertTrue(saved.all { it.temporary && it.text.isEmpty() && it.files.isEmpty() })
        assertEquals("",runBlocking { app.settings.string("draft.$scope.new") })
        assertEquals("",runBlocking { app.settings.string("draft.$scope.$id") })
        assertTrue(runBlocking { app.cache.sessions(scope) }.none { it.id == id })
        assertTrue(runBlocking { app.cache.messages(scope,id) }.isEmpty())
        assertTrue(vm.state.value.sessions.none { it.id == id })
        ui.runOnIdle { vm.newChat() }
        waitFor { vm.state.value.draft.isEmpty() && !vm.state.value.temporary }
        assertTrue(vm.state.value.deliveries.none { it.temporary })
        control("release-ack"); control("release")
        waitFor { metrics()["active"].n() == 0L }
        refresh()
        assertFalse(runBlocking { app.settings.string("temporary.$scope") }.split('|').contains(id))
        assertTrue(runBlocking { app.settings.deliveries(scope) }.none { it.temporary })
    }
    @Test fun temporaryCleanupCannotDeleteIdleSessionStillPreparingSubmissionAfterNavigation() {
        temporary()
        val paused = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
        var writes = 0; var id = ""
        persistence.beforeDelivery = { if(++writes == 2) { id = it.sessionId; paused.complete(Unit); release.await() } }
        send("P4 temporary preparing navigation"); waitFor { paused.isCompleted }
        try {
            ui.runOnIdle { vm.newChat() }; refresh()
            assertEquals(id,runBlocking { api.apply { connect() }.session(id) }.id)
            assertTrue(runBlocking { app.settings.string("temporary.$scope") }.split('|').contains(id))
            assertEquals(0L,metrics()["promptRequests"].n())
        } finally { release.complete(Unit) }
        waitFor { metrics()["promptsAccepted"].n() == 1L && metrics()["active"].n() == 0L }
        refresh()
        assertFalse(runBlocking { app.settings.string("temporary.$scope") }.split('|').contains(id))
    }
    @Test fun existingTemporarySessionIsReservedBeforeItsFirstSuspendedRecoveryWrite() {
        temporary()
        send("P4 first temporary turn")
        waitFor { !vm.state.value.sending && !vm.state.value.busy && vm.state.value.current != null && metrics()["active"].n() == 0L }
        val id = vm.state.value.current!!.id
        val paused = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
        persistence.beforeDelivery = { paused.complete(Unit); release.await() }
        send("P4 second temporary turn paused before persistence"); waitFor { paused.isCompleted }
        try {
            ui.runOnIdle { vm.newChat() }; refresh()
            assertEquals(id,runBlocking { api.apply { connect() }.session(id) }.id)
            assertTrue(runBlocking { app.settings.string("temporary.$scope") }.split('|').contains(id))
            assertEquals(1L,metrics()["promptRequests"].n())
        } finally { persistence.beforeDelivery = {}; release.complete(Unit) }
        waitFor { metrics()["promptsAccepted"].n() == 2L && metrics()["active"].n() == 0L }
        refresh()
        assertFalse(runBlocking { app.settings.string("temporary.$scope") }.split('|').contains(id))
    }
    @Test fun replacementIntentAndEditedDraftSurviveFreshViewModelInSameSession() {
        // Discovery enables the composer before the independent history refresh completes.
        // This test needs the seeded history row, not merely a connected transport.
        waitFor { vm.state.value.sessions.any { it.id == "ses_fixture_000" } }
        val session = vm.state.value.sessions.first { it.id == "ses_fixture_000" }
        ui.runOnIdle { vm.openSession(session) }; waitFor { !vm.state.value.loading && vm.state.value.messages.size == 2 }
        val user = vm.state.value.messages.first(); val tail = vm.state.value.messages.last().id
        ui.runOnIdle { vm.replaceMessage(user,false,tail) }
        waitFor { vm.state.value.replacement != null && vm.state.value.draft == user.text }
        ui.runOnIdle { vm.draft("P4 edited replacement survives recreation") }
        // Flush through lifecycle before destroying the old owner.
        ui.runOnIdle { vm.foreground(false) }
        waitFor { runBlocking { app.settings.string("draft.$scope.${session.id}") } == "P4 edited replacement survives recreation" }
        restart()
        assertEquals(session.id,vm.state.value.current?.id)
        assertEquals(TailReplacement(session.id,user.id,tail),vm.state.value.replacement)
        assertEquals("P4 edited replacement survives recreation",vm.state.value.draft)
        ui.runOnIdle { vm.send() }
        waitFor { !vm.state.value.sending && !vm.state.value.busy && vm.state.value.messages.any { it.role == "assistant" && it.id != tail } }
        assertNull(vm.state.value.error); assertEquals(session.id,vm.state.value.current?.id)
        assertNull(vm.state.value.replacement)
        assertEquals("",runBlocking { app.settings.string("replacement.$scope.${session.id}") })
        assertEquals(1L,metrics()["revertStages"].n()); assertEquals(1L,metrics()["revertCommits"].n())
        assertTrue(vm.state.value.messages.none { it.id == user.id || it.id == tail })
        assertEquals(1L,metrics()["promptRequests"].n())
    }
    @Test fun fileBackedAttachmentManifestAndNormalDraftRestoreAcrossFreshViewModel() {
        attach(); val files = vm.state.value.attachments
        ui.runOnIdle { vm.draft("P4 ordinary draft restoration"); vm.foreground(false) }
        waitFor { runBlocking { app.settings.string("draft.$scope.new") } == "P4 ordinary draft restoration" }
        restart()
        assertEquals("P4 ordinary draft restoration",vm.state.value.draft)
        assertEquals(files,vm.state.value.attachments)
        assertEquals("Synthetic attachment A",File(URI(files.single().uri)).readText())
    }
    @Test fun missingSavedFileFailsWholeManifestInsteadOfSilentlyDroppingIt() = runBlocking {
        val attachments = AttachmentStore(app); val key = "missing-${UUID.randomUUID()}"
        val file = attachments.prepare(first)
        try {
            attachments.save(key,listOf(file)); attachments.discard(listOf(file))
            assertTrue(runCatching { attachments.load(key) }.exceptionOrNull() is IllegalArgumentException)
        } finally { attachments.clear(key); attachments.discard(listOf(file)) }
    }
    @Test fun concurrentTemporaryRegistryUpdatesDoNotLoseOwnedIds() = runBlocking {
        val key = "registry-${UUID.randomUUID()}"
        coroutineScope { (1..40).map { launch { app.settings.updateTemporary(key,add = setOf("ses_test_$it")) } }.joinAll() }
        assertEquals(40,app.settings.string("temporary.$key").split('|').size)
        coroutineScope { (1..20).map { launch { app.settings.updateTemporary(key,remove = setOf("ses_test_$it")) } }.joinAll() }
        assertEquals((21..40).map { "ses_test_$it" }.toSet(),app.settings.string("temporary.$key").split('|').toSet())
        app.settings.put("temporary.$key","")
    }
    @Test fun privacyToggleConvertsSameDraftAndFilesInBothDirectionsBeforeSend() {
        attach(); val original = vm.state.value.attachments.single()
        ui.runOnIdle { vm.draft("P5 same draft and selected file") }
        temporary()
        val privateFile = vm.state.value.attachments.single()
        assertEquals("P5 same draft and selected file",vm.state.value.draft)
        assertTrue(privateFile.uri.contains("/temporary/")); assertFalse(File(URI(original.uri)).exists())
        assertTrue(AttachmentStore(app).load("$scope.new").isEmpty())
        assertEquals("",runBlocking { app.settings.string("draft.$scope.new") })
        temporary(false)
        val normalFile = vm.state.value.attachments.single()
        assertFalse(normalFile.uri.contains("/temporary/")); assertFalse(File(URI(privateFile.uri)).exists())
        assertEquals("Synthetic attachment A",File(URI(normalFile.uri)).readText())
        ui.runOnIdle { vm.foreground(false) }
        waitFor { runBlocking { app.settings.string("draft.$scope.new") } == "P5 same draft and selected file" }
        assertEquals(listOf(normalFile),AttachmentStore(app).load("$scope.new"))
        assertEquals(0L,metrics()["promptRequests"].n())
    }
    @Test fun typingWhilePrivacyClearIsSuspendedNeverEntersNormalDraftPersistence() {
        attach(); ui.runOnIdle { vm.draft("P5 normal before conversion"); vm.foreground(false) }
        waitFor { runBlocking { app.settings.string("draft.$scope.new") } == "P5 normal before conversion" }
        val paused = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
        persistence.beforeDraft = { key,value -> if(key == "draft.$scope.new" && value.isEmpty()) { paused.complete(Unit); release.await() } }
        var toggle: Job? = null
        ui.runOnIdle { toggle = vm.setTemporary(true) }; waitFor { paused.isCompleted }
        try {
            assertTrue(vm.state.value.temporary); assertTrue(vm.state.value.privacyChanging)
            ui.runOnIdle { vm.draft("P5 private text typed during conversion"); vm.send() }
            assertEquals(0L,metrics()["promptRequests"].n())
        } finally { release.complete(Unit); persistence.beforeDraft = { _,_ -> } }
        waitFor { toggle!!.isCompleted && !vm.state.value.privacyChanging }
        assertEquals("P5 private text typed during conversion",vm.state.value.draft)
        assertEquals("",runBlocking { app.settings.string("draft.$scope.new") })
        assertTrue(AttachmentStore(app).load("$scope.new").isEmpty())
    }
    @Test fun cancelledPrivacyConversionCannotRestoreItsOldManifestIntoNewChat() {
        attach(); val old = vm.state.value.attachments.single()
        val paused = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
        persistence.beforeDraft = { key,value -> if(key == "draft.$scope.new" && value.isEmpty()) { paused.complete(Unit); release.await() } }
        var toggle: Job? = null
        ui.runOnIdle { vm.draft("P5 convert then navigate"); toggle = vm.setTemporary(true) }
        waitFor { paused.isCompleted }
        try {
            ui.runOnIdle { vm.newChat(); vm.draft("P5 newer normal owner") }
        } finally { release.complete(Unit); persistence.beforeDraft = { _,_ -> } }
        waitFor { toggle!!.isCompleted && !File(URI(old.uri)).exists() }
        ui.runOnIdle { vm.foreground(false) }
        waitFor { runBlocking { app.settings.string("draft.$scope.new") } == "P5 newer normal owner" }
        assertFalse(vm.state.value.temporary); assertEquals("P5 newer normal owner",vm.state.value.draft)
        assertTrue(vm.state.value.attachments.isEmpty()); assertTrue(AttachmentStore(app).load("$scope.new").isEmpty())
        assertEquals(0L,metrics()["promptRequests"].n())
    }
    @Test fun reconnectDuringCancelledPrivacyConversionCannotRestoreItsOldManifest() {
        attach(); val old = vm.state.value.attachments.single()
        val paused = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
        persistence.beforeDraft = { key,value -> if(key == "draft.$scope.new" && value.isEmpty()) { paused.complete(Unit); release.await() } }
        var toggle: Job? = null
        ui.runOnIdle { vm.draft("P5 private conversion before reconnect"); toggle = vm.setTemporary(true) }
        waitFor { paused.isCompleted }
        try { ui.runOnIdle { vm.selectProfile(profile) } }
        finally { release.complete(Unit); persistence.beforeDraft = { _,_ -> } }
        waitFor { toggle!!.isCompleted && vm.state.value.connected && !vm.state.value.loading && !File(URI(old.uri)).exists() }
        assertFalse(vm.state.value.temporary); assertTrue(vm.state.value.attachments.isEmpty())
        assertEquals("",vm.state.value.draft); assertTrue(AttachmentStore(app).load("$scope.new").isEmpty())
        assertEquals(0L,metrics()["promptRequests"].n())
    }
    @Test fun cancelledPrivacyRollbackCannotEraseANewerOwnersAttachmentManifest() {
        attach(); val old = vm.state.value.attachments.single()
        val paused = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
        persistence.beforeDraft = { key,value -> if(key == "draft.$scope.new" && value.isEmpty()) { paused.complete(Unit); release.await() } }
        var toggle: Job? = null; var selection: Job? = null
        ui.runOnIdle { toggle = vm.setTemporary(true) }; waitFor { paused.isCompleted }
        try {
            ui.runOnIdle {
                vm.newChat(); vm.draft("P5 new attachment owner")
                assertTrue(vm.beginAttachmentSelection()); selection = vm.completeAttachmentSelection(listOf(first))
            }
        } finally { release.complete(Unit); persistence.beforeDraft = { _,_ -> } }
        waitFor { toggle!!.isCompleted && selection!!.isCompleted && !File(URI(old.uri)).exists() }
        val newer = vm.state.value.attachments.single()
        assertNotEquals(old.uri,newer.uri); assertTrue(File(URI(newer.uri)).isFile)
        assertEquals(listOf(newer),AttachmentStore(app).load("$scope.new"))
        assertEquals("P5 new attachment owner",vm.state.value.draft)
    }
    @Test fun rollbackCanRemoveAnOwnedManifestEvenWhenItsPreparedFileIsMissing() = runBlocking {
        val attachments = AttachmentStore(app); val key = "p5-missing-ownership-${UUID.randomUUID()}"
        val file = attachments.prepare(first)
        try {
            attachments.save(key,listOf(file)); attachments.discard(listOf(file))
            assertTrue(runCatching { attachments.load(key) }.isFailure)
            attachments.clearIfMatches(key,listOf(file.copy(name = "not this owner")))
            assertTrue(runCatching { attachments.load(key) }.isFailure)
            attachments.clearIfMatches(key,listOf(file))
            assertTrue(attachments.load(key).isEmpty())
        } finally { attachments.clear(key); attachments.discard(listOf(file)) }
    }
    @Test fun failedPrivacyCopyKeepsEveryOriginalUsableAndFailsClosed() {
        attach(); val files = vm.state.value.attachments
        // A directory at the destination exercises an actual filesystem error,
        // without changing the production UID or adding a shipping test hook.
        val root = File(app.filesDir,"attachment-drafts/temporary")
        val backup = File(app.filesDir,"phase5-temporary-backup-${UUID.randomUUID()}")
        assertTrue(root.renameTo(backup)); assertTrue(root.createNewFile())
        try {
            var toggle: Job? = null
            ui.runOnIdle { vm.draft("P5 failed conversion remains private"); toggle = vm.setTemporary(true) }
            waitFor { toggle!!.isCompleted && !vm.state.value.privacyChanging }
            assertTrue(vm.state.value.temporary); assertEquals(files,vm.state.value.attachments)
            assertTrue(files.all { File(URI(it.uri)).isFile })
            assertTrue(vm.state.value.error.orEmpty().contains("Privacy conversion could not complete"))
            assertTrue(AttachmentStore(app).load("$scope.new").isEmpty())
            assertEquals(0L,metrics()["promptRequests"].n())
        } finally { assertTrue(root.delete()); assertTrue(backup.renameTo(root)) }
    }
    @Test fun restoredCameraReservationOnlyAttachesToMatchingNormalDraft() {
        val key = vm.cameraOwnerKey()
        var job: Job? = null
        ui.runOnIdle { job = vm.confirmCameraAttachment(first,key,true) }
        waitFor { job!!.isCompleted }; assertEquals(1,vm.state.value.attachments.size)
        ui.runOnIdle { assertNull(vm.confirmCameraAttachment(first,"different-draft",true)) }
        assertEquals(1,vm.state.value.attachments.size)
        assertTrue(vm.state.value.error.orEmpty().contains("no longer belongs"))
        ui.runOnIdle { vm.dismissError() }
        temporary()
        val converted = vm.state.value.attachments
        ui.runOnIdle { assertNull(vm.confirmCameraAttachment(first,vm.cameraOwnerKey(),true)) }
        assertEquals(1,converted.size); assertEquals(converted,vm.state.value.attachments); assertEquals(0L,metrics()["promptRequests"].n())
    }
    @Test fun onlyAbandonedOldCapturesArePrunedAndOtherCacheFilesSurvive() {
        val captures = File(app.cacheDir,"captures").apply { mkdirs() }
        val old = File(captures,"p4-abandoned.jpg").apply { writeText("old"); setLastModified(System.currentTimeMillis()-48*60*60*1000L) }
        val active = File(captures,"p4-active.jpg").apply { writeText("active") }
        val unrelated = File(app.cacheDir,"p4-unrelated-cache").apply { writeText("untouched"); setLastModified(old.lastModified()) }
        try {
            AttachmentStore(app).prune(); assertFalse(old.exists()); assertTrue(active.exists()); assertTrue(unrelated.exists())
        } finally { old.delete(); active.delete(); unrelated.delete() }
    }
    @Test fun cancellingPreparationRollsBackWholeSelectionAndRetryReadsAgainWithoutSending() {
        attach()
        var read: Job? = null
        ui.runOnIdle {
            assertTrue(vm.beginAttachmentSelection())
            read = vm.completeAttachmentSelection(listOf(android.net.Uri.parse("content://app.lattice.test.phase3files/phase4-slow")))
        }
        waitFor { vm.state.value.preparingAttachments }
        ui.runOnIdle { vm.cancelAttachmentPreparation() }
        waitFor { read!!.isCompleted && !vm.state.value.preparingAttachments }
        assertEquals(1,vm.state.value.attachments.size)
        ui.runOnIdle { vm.retryAttachmentPreparation() }
        waitFor { vm.state.value.attachments.size == 2 && !vm.state.value.preparingAttachments }
        assertEquals(1024*1024,vm.state.value.attachments.last().size)
        assertEquals(0L,metrics()["promptRequests"].n())
    }
    private class GatePersistence(private val real: SendPersistence): SendPersistence {
        var beforeDelivery: suspend (DeliveryRecord) -> Unit = {}
        var beforeDraft: suspend (String,String) -> Unit = { _,_ -> }
        override suspend fun writeDraft(key: String,value: String) { beforeDraft(key,value); real.writeDraft(key,value) }
        override suspend fun delivery(scope: String,record: DeliveryRecord) { beforeDelivery(record); real.delivery(scope,record) }
        override suspend fun settleDelivery(scope: String,token: String) = real.settleDelivery(scope,token)
    }
}
