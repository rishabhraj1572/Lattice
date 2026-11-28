package app.lattice

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lattice.data.*
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TestName
import org.junit.runner.RunWith

/** Authoritative dictation commits, independent of whether Compose has observed a newer draft. */
@RunWith(AndroidJUnit4::class)
class Phase3DraftCommitTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    @get:Rule val name = TestName()
    private lateinit var vm: ChatViewModel
    private val profile = ServerProfile(id = "draft-commit-${java.util.UUID.randomUUID()}",name = "Draft commit · synthetic",
        url = "http://10.0.2.2:4103",allowLocalHttp = true)
    private fun waitFor(check: () -> Boolean) = ui.waitUntil(20_000,check)
    @Before fun setup() {
        runBlocking { OpenCodeApi(profile).call("/test/reset","POST",scoped = false) }
        vm = ViewModelProvider(ui.activity)[ChatViewModel::class.java]
        waitFor { vm.state.value.ready }
        ui.runOnIdle { vm.selectProfile(profile,true) }
        waitFor { vm.state.value.profile?.id == profile.id && vm.state.value.connected && !vm.state.value.loading }
        ui.runOnIdle { vm.newChat(); vm.draft("Original draft") }
    }
    @After fun cleanup() {
        val metrics = runBlocking { OpenCodeApi(profile).call("/test/metrics",scoped = false).o() }
        assertTrue("Draft commits never submit a prompt",metrics["phases"].a().isEmpty())
        val dir = File(InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
            ?: File(ui.activity.getExternalFilesDir(null),"phase3-draft-commit").path).apply { mkdirs() }
        File(dir,"${name.methodName}-summary.txt").writeText("draft=${vm.state.value.draft}\nrevision=${vm.state.value.draftRevision}\nsyntheticPromptRuns=${metrics["phases"].a().size}\n")
        runBlocking { OpenCodeApi(profile).call("/test/release","POST",scoped = false) }
    }
    private fun assertDraft(text: String) {
        assertEquals(text,vm.state.value.draft)
        ui.onNodeWithContentDescription("Message input").assertTextEquals(text)
    }
    @Test fun currentRevisionCommitsExactlyOnceAndPersistsAsAnEditableDraft() {
        ui.runOnIdle {
            val expected = vm.state.value
            assertTrue(vm.commitDictation(expected,"Original draft synthetic dictation"))
            assertFalse("A result is one-use even if delivered twice",vm.commitDictation(expected,"Duplicate result"))
            vm.foreground(false) // Flush the ordinary draft store, not a separate dictation store.
        }
        val settings = (ui.activity.application as LatticeApplication).settings
        waitFor { runBlocking { settings.string("draft.${LocalCache.scope(profile)}.new") == "Original draft synthetic dictation" } }
        assertDraft("Original draft synthetic dictation")
        ui.onNodeWithContentDescription("Message input").performTextInput(" edited")
        assertDraft("Original draft synthetic dictation edited")
    }
    @Test fun unrenderedNewerDraftIsRejectedInTheSameMainThreadTurn() {
        ui.runOnIdle {
            val expected = vm.state.value
            vm.draft("Newer authoritative draft")
            assertFalse(vm.commitDictation(expected,"Stale transcription"))
            assertEquals("Newer authoritative draft",vm.state.value.draft)
        }
        assertDraft("Newer authoritative draft")
    }
    @Test fun changedAwayAndBackToTheSameTextStillRejectsAnOldRevision() {
        ui.runOnIdle {
            val expected = vm.state.value
            vm.draft("Intervening edit"); vm.draft(expected.draft)
            assertFalse(vm.commitDictation(expected,"Stale transcription"))
        }
        assertDraft("Original draft")
    }
    @Test fun newConversationWithIdenticalTextCannotReceiveOldResults() {
        ui.runOnIdle {
            val expected = vm.state.value
            vm.newChat(); vm.draft(expected.draft)
            assertFalse(vm.commitDictation(expected,"Wrong conversation"))
        }
        assertDraft("Original draft")
    }
    @Test fun reopeningTheSameSessionAndTextInvalidatesTheOldViewRevision() {
        val session = vm.state.value.sessions.first()
        ui.runOnIdle { vm.openSession(session) }; waitFor { !vm.state.value.loading }
        ui.runOnIdle {
            vm.draft("Same session text"); val expected = vm.state.value
            vm.openSession(session); vm.draft(expected.draft)
            assertEquals(expected.conversationKey,vm.state.value.conversationKey)
            assertFalse(vm.commitDictation(expected,"Stale view"))
        }
        waitFor { !vm.state.value.loading }; assertDraft("Same session text")
    }
    @Test fun profileChangeRejectsOldResultsEvenWithTheSameDraftText() {
        ui.runOnIdle {
            val expected = vm.state.value
            vm.selectProfile(profile.copy(id = "${profile.id}-other"),true); vm.draft(expected.draft)
            assertFalse(vm.commitDictation(expected,"Wrong profile"))
        }
        waitFor { vm.state.value.connected && !vm.state.value.loading }; assertDraft("Original draft")
    }
    @Test fun unrelatedUiPreferenceChangesDoNotInvalidateAnUnchangedDraft() {
        ui.runOnIdle {
            val expected = vm.state.value
            vm.displayName("Synthetic Viewer")
            assertTrue(vm.commitDictation(expected,"Valid transcription"))
        }
        assertDraft("Valid transcription")
    }
}
