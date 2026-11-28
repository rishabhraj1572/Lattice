package app.lattice

import android.net.Uri
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.lattice.data.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Real ContentResolver reads and ViewModel mutations; only the isolated external fixture. */
@RunWith(AndroidJUnit4::class)
class Phase3AttachmentTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private lateinit var vm: ChatViewModel
    private val profile = ServerProfile(id = "phase3-attachment-synthetic",name = "Phase3 attachments · synthetic",url = "http://10.0.2.2:4103",allowLocalHttp = true)
    private val first = Uri.parse("content://app.lattice.test.phase3files/first")
    private val second = Uri.parse("content://app.lattice.test.phase3files/second")
    private fun waitFor(check: () -> Boolean) = ui.waitUntil(20_000,check)
    @Before fun setup() {
        runBlocking { OpenCodeApi(profile).call("/test/reset","POST",scoped = false) }
        vm = ViewModelProvider(ui.activity)[ChatViewModel::class.java]
        waitFor { vm.state.value.ready }
        ui.runOnIdle { vm.selectProfile(profile,true) }
        waitFor { vm.state.value.profile?.id == profile.id && vm.state.value.connected && !vm.state.value.loading }
        ui.runOnIdle { vm.newChat() }
    }
    @After fun cleanup() {
        runBlocking { OpenCodeApi(profile).call("/test/release","POST",scoped = false) }
    }
    private fun attach(uri: Uri) {
        var read: Job? = null
        ui.runOnIdle { assertTrue(vm.beginAttachmentSelection()); read = vm.completeAttachmentSelection(listOf(uri)) }
        assertNotNull(read); waitFor { read!!.isCompleted }
    }
    @Test fun validPickerReadsBytesAndCancelledPickerCanBeReopened() {
        ui.runOnIdle {
            assertTrue(vm.beginAttachmentSelection()); assertNull(vm.completeAttachmentSelection(emptyList()))
            assertNull(vm.completeAttachmentSelection(listOf(first)))
        }
        attach(first)
        val saved = vm.state.value.attachments.single()
        assertEquals("phase3-first.txt",saved.name); assertEquals("Synthetic attachment A".toByteArray().size,saved.size)
        assertEquals("text/plain",saved.mime)
        assertEquals("Synthetic attachment A",java.io.File(java.net.URI(saved.uri)).readText())
        assertNull(vm.state.value.error)
    }
    @Test fun latePickerResultDoesNotAttachAfterNavigatingAwayAndBack() {
        val session = vm.state.value.sessions.first()
        ui.runOnIdle {
            vm.openSession(session)
        }
        waitFor { !vm.state.value.loading }
        ui.runOnIdle {
            assertTrue(vm.beginAttachmentSelection()); vm.newChat(); vm.openSession(session)
            assertNull(vm.completeAttachmentSelection(listOf(first)))
        }
        waitFor { !vm.state.value.loading }
        assertTrue(vm.state.value.attachments.isEmpty()); assertNull(vm.state.value.error)
    }
    @Test fun inFlightReadCannotMutateANewConversationOrShowItsReadError() {
        var read: Job? = null
        ui.runOnIdle {
            assertTrue(vm.beginAttachmentSelection()); read = vm.completeAttachmentSelection(listOf(first))
            vm.newChat()
        }
        waitFor { read!!.isCompleted }; assertTrue(vm.state.value.attachments.isEmpty())
        ui.runOnIdle {
            assertTrue(vm.beginAttachmentSelection()); read = vm.completeAttachmentSelection(listOf(Uri.parse("content://app.lattice.test.phase3files/missing")))
            vm.newChat()
        }
        waitFor { read!!.isCompleted }; assertTrue(vm.state.value.attachments.isEmpty()); assertNull(vm.state.value.error)
    }
    @Test fun removalDuringAReadDoesNotResurrectRemovedFiles() {
        attach(first); var read: Job? = null
        ui.runOnIdle {
            assertTrue(vm.beginAttachmentSelection()); read = vm.completeAttachmentSelection(listOf(second))
            vm.removeAttachment(0)
        }
        waitFor { read!!.isCompleted }; assertTrue(vm.state.value.attachments.isEmpty()); assertNull(vm.state.value.error)
    }
    @Test fun sendInvalidatesAnEarlierPickerWithoutAddingFilesToTheNextDraft() {
        ui.runOnIdle {
            assertTrue(vm.beginAttachmentSelection()); vm.draft("Synthetic attachment ownership send"); vm.send()
            assertNull(vm.completeAttachmentSelection(listOf(first)))
        }
        waitFor { !vm.state.value.sending && !vm.state.value.busy && vm.state.value.messages.any { it.role == "assistant" } }
        assertTrue(vm.state.value.attachments.isEmpty()); assertNull(vm.state.value.error)
    }
}
