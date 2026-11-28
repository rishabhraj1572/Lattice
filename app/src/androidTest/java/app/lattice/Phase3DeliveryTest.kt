package app.lattice

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.lattice.data.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** ACKs are independently gated by the external loopback fixture; no live connection is used. */
@RunWith(AndroidJUnit4::class)
class Phase3DeliveryTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private lateinit var vm: ChatViewModel
    private val profile = ServerProfile(id = "phase3-delivery-${java.util.UUID.randomUUID()}",name = "Phase3 delivery · synthetic",url = "http://10.0.2.2:4103",allowLocalHttp = true)
    private fun fixture() = OpenCodeApi(profile)
    private fun control(path: String, value: JsonObject = obj()) = runBlocking { fixture().call("/test/$path","POST",value,scoped = false) }
    private fun metrics() = runBlocking { fixture().call("/test/metrics",scoped = false).o() }
    private fun waitFor(check: () -> Boolean) = ui.waitUntil(20_000,check)
    @Before fun setup() {
        control("reset")
        vm = ViewModelProvider(ui.activity)[ChatViewModel::class.java]
        waitFor { vm.state.value.ready }
        ui.runOnIdle { vm.selectProfile(profile,true) }
        waitFor { vm.state.value.profile?.id == profile.id && vm.state.value.connected && !vm.state.value.loading }
        ui.runOnIdle { vm.newChat(); vm.selectModel(vm.state.value.discovery.models.single()) }
    }
    @After fun cleanup() {
        control("release-ack"); control("release")
    }
    private fun send(text: String) {
        ui.runOnIdle { vm.draft(text); vm.send() }
        waitFor { metrics()["promptsAccepted"].n() >= 1 }
    }
    private fun hold(mode: String = "hold", stream: Boolean = true) {
        control("config",obj("ackMode" to mode.j(),"holdPhases" to JsonArray(if(stream) listOf("start".j()) else emptyList())))
    }
    @Test fun earlySnapshotDoesNotShowTwoCopiesBeforeTheExactAcknowledgment() {
        hold()
        val text = "Synthetic early snapshot ownership"
        send(text)
        val token = vm.state.value.messages.single { it.text == text }.uiKey
        val id = vm.state.value.current!!.id
        val authoritative = runBlocking { val client = fixture(); client.connect(); client.messages(id) }.single { it.role == "user" }
        assertNotEquals(token,authoritative.id)
        var refresh: Job? = null
        ui.runOnIdle { refresh = vm.refreshNow() }
        waitFor { refresh!!.isCompleted }
        ui.waitForIdle()
        assertTrue("ACK is still pending",vm.state.value.sending)
        assertEquals("Never briefly duplicate the submitted user turn",1,vm.state.value.messages.count { it.text == text })
        assertEquals(token,vm.state.value.messages.single { it.text == text }.uiKey)
        control("release-ack")
        waitFor { !vm.state.value.sending && vm.state.value.deliveries.isEmpty() }
        val row = vm.state.value.messages.single { it.text == text }
        assertEquals(authoritative.id,row.id); assertEquals(token,row.uiKey)
        ui.onAllNodesWithText(text).assertCountEquals(1)
    }
    @Test fun immediateNewChatSendDoesNotRestoreConsumedTextIntoTheNextDraft() {
        hold()
        val text = "Synthetic draft consumed before delayed new-chat restoration"
        // Intentionally no await between navigation, typing and sending. The disk
        // restoration must retain navigation-time ownership across its suspensions.
        ui.runOnIdle { vm.newChat(); vm.draft(text); vm.send() }
        waitFor { metrics()["promptsAccepted"].n() == 1L }
        val session = vm.state.value.current!!
        assertEquals("Consumed text must not reappear as a next draft","",vm.state.value.draft)
        val settings = (ui.activity.application as LatticeApplication).settings
        assertEquals("",runBlocking { settings.string("draft.${LocalCache.scope(profile)}.${session.id}") })
        assertEquals(1,vm.state.value.messages.count { it.text == text })
        ui.runOnIdle { vm.draft("Synthetic deliberately typed next draft") }
        control("release-ack"); control("release")
        waitFor { !vm.state.value.sending && !vm.state.value.busy && vm.state.value.deliveries.isEmpty() }
        assertEquals("Synthetic deliberately typed next draft",vm.state.value.draft)
        assertEquals(1L,metrics()["promptRequests"].n())
    }
    @Test fun terminalBeforeAckDoesNotResurrectBusyOrLoseTheNextDraft() {
        hold(stream = false)
        val text = "Synthetic terminal before ACK"
        send(text)
        ui.runOnIdle { vm.draft("Synthetic next draft survives") }
        waitFor { metrics()["active"].n() == 0L && vm.state.value.messages.any { it.role == "assistant" && it.completedAt > 0 } }
        assertEquals(1L,metrics()["pendingAcks"].n())
        var refresh: Job? = null
        ui.runOnIdle { refresh = vm.refreshNow() }
        waitFor { refresh!!.isCompleted }
        assertTrue("An HTTP acknowledgment is still pending",vm.state.value.sending)
        assertFalse("A completed server task must not be resurrected by pending submission ownership",vm.state.value.busy)
        assertTrue(vm.state.value.activeSessions.isEmpty())
        control("release-ack")
        waitFor { !vm.state.value.sending && !vm.state.value.busy && vm.state.value.deliveries.isEmpty() }
        assertEquals("Synthetic next draft survives",vm.state.value.draft)
        assertEquals(1,vm.state.value.messages.count { it.text == text })
        assertEquals(1L,metrics()["promptRequests"].n())
        assertTrue(vm.state.value.activeSessions.isEmpty()); assertNull(vm.state.value.error)
    }
    @Test fun lateAckFromAnotherConversationCannotClearANewerSend() {
        hold()
        send("Synthetic first conversation held")
        val first = vm.state.value.current!!
        ui.runOnIdle { vm.newChat(); vm.draft("Synthetic second conversation held"); vm.send() }
        waitFor { metrics()["promptsAccepted"].n() == 2L }
        val second = vm.state.value.current!!
        val token = vm.state.value.sendingToken
        assertNotEquals(first.id,second.id)
        control("release-ack",obj("sessionID" to first.id.j()))
        waitFor { vm.state.value.deliveries.any { it.sessionId == first.id && it.acknowledgedId.isNotBlank() } }
        assertEquals(second.id,vm.state.value.current?.id)
        assertTrue(vm.state.value.sending); assertEquals(token,vm.state.value.sendingToken)
        assertEquals(1L,metrics()["pendingAcks"].n())
        control("release-ack",obj("sessionID" to second.id.j()))
        waitFor { !vm.state.value.sending }
        assertEquals(2L,metrics()["promptRequests"].n())
        assertNull(vm.state.value.error)
    }
    @Test fun returningToAHeldSendRestoresSubmissionOwnershipWithoutInventingServerActivity() {
        hold(stream = false)
        send("Synthetic navigate away from a held ACK")
        val session = vm.state.value.current!!
        val token = vm.state.value.sendingToken
        waitFor { metrics()["active"].n() == 0L }
        ui.runOnIdle { vm.newChat(); vm.openSession(session) }
        waitFor { !vm.state.value.loading }
        var refresh: Job? = null
        ui.runOnIdle { refresh = vm.refreshNow() }
        waitFor { refresh!!.isCompleted }
        assertTrue(vm.state.value.sending); assertEquals(token,vm.state.value.sendingToken)
        assertFalse(vm.state.value.busy); assertTrue(vm.state.value.activeSessions.isEmpty())
        ui.runOnIdle { vm.draft("Synthetic next draft is not submitted"); vm.send() }
        assertEquals(1L,metrics()["promptRequests"].n())
        control("release-ack")
        waitFor { !vm.state.value.sending && vm.state.value.deliveries.isEmpty() }
        assertEquals("Synthetic next draft is not submitted",vm.state.value.draft)
        assertFalse(vm.state.value.busy)
    }
    @Test fun droppedAcknowledgmentReconcilesRequestedIdWithoutRetryOrRestoringAsUnsent() {
        hold("hold-drop",stream = false)
        val text = "Synthetic accepted request with lost ACK"
        send(text)
        val requested = vm.state.value.messages.single { it.text == text }.id
        assertTrue(requested.startsWith("msg_"))
        ui.runOnIdle { vm.draft("Keep this newer synthetic draft") }
        waitFor { metrics()["active"].n() == 0L }
        control("release-ack")
        waitFor { !vm.state.value.sending && !vm.state.value.busy && vm.state.value.error != null }
        assertEquals("Keep this newer synthetic draft",vm.state.value.draft)
        // The requested ID now permits exact confirmation even when the ACK is
        // lost. A confirmed row must not remain blocked as unknown delivery.
        var refresh: Job? = null; ui.runOnIdle { refresh = vm.refreshNow() }
        waitFor { refresh!!.isCompleted && vm.state.value.deliveries.isEmpty() }
        assertEquals(1,vm.state.value.messages.count { it.id == requested && it.text == text })
        assertTrue(vm.state.value.messages.none { it.text == text && it.delivery in setOf(OutgoingMessages.FAILED,OutgoingMessages.UNCERTAIN) })
        assertEquals(1L,metrics()["promptRequests"].n()); assertEquals(1L,metrics()["promptsAccepted"].n())
        assertEquals(1,runBlocking { val client = fixture(); client.connect(); client.messages(vm.state.value.current!!.id) }.count { it.text == text })
    }
    @Test fun modelPreparationFailureRestoresTheDraftWithoutAnyPromptPost() {
        control("config",obj("rejectModel" to JsonPrimitive(true)))
        val text = "Synthetic pre-submission preparation failure"
        ui.runOnIdle { vm.draft(text); vm.send() }
        waitFor { !vm.state.value.sending && vm.state.value.error != null }
        assertEquals(text,vm.state.value.draft)
        assertEquals(0L,metrics()["promptRequests"].n())
        assertTrue(vm.state.value.deliveries.isEmpty())
        assertTrue(vm.state.value.messages.none { it.text == text })
    }
    @Test fun lateFailureFromAPreviousProfileCannotMutateTheCurrentSendOrDraft() {
        hold("hold-drop",stream = false)
        send("Synthetic old profile request loses its ACK")
        val first = vm.state.value.current!!
        waitFor { metrics()["active"].n() == 0L }
        val nextProfile = profile.copy(id = "phase3-delivery-next-${java.util.UUID.randomUUID()}")
        ui.runOnIdle { vm.selectProfile(nextProfile,true) }
        waitFor { vm.state.value.profile?.id == nextProfile.id && vm.state.value.connected && !vm.state.value.loading }
        hold()
        ui.runOnIdle { vm.newChat(); vm.selectModel(vm.state.value.discovery.models.single()); vm.draft("Synthetic current profile send"); vm.send() }
        waitFor { metrics()["promptsAccepted"].n() == 2L }
        val second = vm.state.value.current!!
        val token = vm.state.value.sendingToken
        ui.runOnIdle { vm.draft("Synthetic current profile next draft") }
        control("release-ack",obj("sessionID" to first.id.j()))
        waitFor { metrics()["acksDropped"].n() == 1L && runBlocking { (ui.activity.application as LatticeApplication).settings.deliveries(LocalCache.scope(profile)) }.any { it.sessionId == first.id && it.submissionStarted && it.acknowledgedId.isBlank() } }
        ui.waitForIdle()
        assertEquals(nextProfile.id,vm.state.value.profile?.id); assertEquals(second.id,vm.state.value.current?.id)
        assertTrue(vm.state.value.sending); assertEquals(token,vm.state.value.sendingToken)
        assertEquals("Synthetic current profile next draft",vm.state.value.draft)
        assertNull(vm.state.value.error)
        assertTrue(vm.state.value.deliveries.none { it.sessionId == first.id })
        control("release-ack",obj("sessionID" to second.id.j()))
        waitFor { !vm.state.value.sending }
        assertEquals(2L,metrics()["promptRequests"].n())
    }
}
