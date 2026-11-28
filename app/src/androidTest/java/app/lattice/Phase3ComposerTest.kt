package app.lattice

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.lattice.data.*
import app.lattice.ui.Composer
import app.lattice.ui.LatticeTheme
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File

/** Component tests use synthetic local state: no server, permission grant, or microphone capture. */
@RunWith(AndroidJUnit4::class)
class Phase3ComposerTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private var state by mutableStateOf(ChatState(profile = ServerProfile(id = "composer-fixture"),conversationKey = "local-draft",
        model = ModelChoice("fixture-model","fixture","Fixture model",listOf("budget-16","adaptive-server")),
        connection = Connection(Engine.V2,"fixture",emptySet(),true)))
    private var active by mutableStateOf(true)
    private val device get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val input get() = ui.onNodeWithContentDescription("Message input")
    private var sent = 0
    private val errors = mutableListOf<String>()
    @Before fun content() {
        ui.setContent { LatticeTheme("Light","Default") {
            Box(Modifier.fillMaxSize().imePadding().padding(16.dp),contentAlignment = Alignment.BottomCenter) {
                Composer(state,360.dp,active,onDraft = { state = state.copy(draft = it,draftRevision = state.draftRevision + 1) },
                    onDictationDraft = { expected,text ->
                        if(state.ownsDraft(expected)) { state = state.copy(draft = text,draftRevision = state.draftRevision + 1); true } else false
                    },onModels = {},onAttach = {},
                    onSend = { sent++ },onStop = {},onRemove = { index -> state = state.copy(attachments = state.attachments.filterIndexed { i,_ -> i != index }) },
                    onVariant = { state = state.copy(variant = it) },onError = errors::add)
            }
        } }
    }
    private fun assertSelection(range: TextRange) {
        assertEquals(range,input.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
    }
    private fun fullKeyboardVisible(): Boolean = ui.runOnIdle {
        val decor = ui.activity.window.decorView
        val insets = ViewCompat.getRootWindowInsets(decor)
        val bottom = insets?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
        insets?.isVisible(WindowInsetsCompat.Type.ime()) == true && bottom >= 180 * ui.activity.resources.displayMetrics.density && bottom >= decor.height * .2f
    }
    private fun outputDirectory(): File {
        val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        return (if(output.isNullOrBlank()) File(context.getExternalFilesDir(null),"phase3-components") else File(output,"phase3-components")).apply { mkdirs() }
    }
    private fun shot(name: String) {
        assertTrue(device.takeScreenshot(File(outputDirectory(),"composer-$name.png")))
    }
    private fun keyboardEvidence(name: String) {
        shot(name)
        device.dumpWindowHierarchy(File(outputDirectory(),"composer-$name-hierarchy.xml"))
        File(outputDirectory(),"composer-$name-input-method.txt").writeText(
            device.executeShellCommand("dumpsys input_method").lineSequence().filter { line ->
                listOf("mCurMethodId","mInputShown","mShowRequested","mImeWindowVis","mCurFocusedWindow").any(line::contains)
            }.joinToString("\n"))
    }
    @Test fun menusAndVariantChangesRetainCursorSelectionAndEditorFocus() {
        input.performTextInput("One two three four")
        input.performTextInputSelection(TextRange(4,7))
        ui.onNodeWithContentDescription("Add attachments or choose model").performClick()
        ui.onNodeWithText("Files").assertIsDisplayed(); input.assertIsFocused(); assertSelection(TextRange(4,7))
        device.pressBack()
        ui.onNodeWithText("Files").assertDoesNotExist(); input.assertIsFocused(); assertSelection(TextRange(4,7))
        ui.onNodeWithContentDescription("Reasoning variant: Server default").performClick()
        ui.onNodeWithText("budget-16").performClick()
        assertEquals("budget-16",state.variant); assertSelection(TextRange(4,7)); input.assertIsFocused()
        ui.onNodeWithContentDescription("Close reasoning selector").performClick()
        input.performTextInput("TWO")
        assertEquals("One TWO three four",state.draft); assertSelection(TextRange(7))
        assertEquals(0,sent); assertTrue(errors.isEmpty())
    }
    @Test fun selectionSurvivesAttachmentAndUnrelatedRecompositionButNotDifferentDraftOwner() {
        input.performTextInput("First synthetic draft"); input.performTextInputSelection(TextRange(6))
        ui.runOnIdle { state = state.copy(attachments = listOf(Attachment("fixture.txt","text/plain","data:text/plain;base64,QQ==")),status = "Unrelated update") }
        assertSelection(TextRange(6)); input.assertIsFocused()
        ui.onNodeWithContentDescription("Remove fixture.txt").performClick(); assertSelection(TextRange(6))
        ui.runOnIdle { state = state.copy(conversationKey = "other-draft",draft = "Different owner") }
        assertSelection(TextRange("Different owner".length)); assertEquals(0,sent)
    }
    @Test fun onlyActualVariantIdsAndDefaultAreOfferedAndUnsupportedModelHidesControl() {
        input.performTextInput("Synthetic draft")
        ui.onNodeWithContentDescription("Reasoning variant: Server default").performClick()
        ui.onNodeWithText("budget-16").assertIsDisplayed(); ui.onNodeWithText("adaptive-server").assertIsDisplayed()
        ui.onNodeWithText("Default").assertIsDisplayed()
        listOf("Low","Medium","High").forEach { ui.onNodeWithText(it).assertDoesNotExist() }
        ui.runOnIdle { state = state.copy(model = state.model!!.copy(variants = emptyList()),variant = "") }
        ui.onNodeWithContentDescription("Server-supported model variants").assertDoesNotExist()
        ui.onNodeWithContentDescription("Reasoning variant: Server default").assertDoesNotExist()
    }
    @Test fun navigationCancelsConsentAndMenusAndDisablesHiddenActions() {
        ui.onNodeWithContentDescription("Voice input").performClick(); ui.onNodeWithText("Dictate with Android").assertIsDisplayed()
        ui.runOnIdle { active = false }
        ui.onNodeWithText("Dictate with Android").assertDoesNotExist()
        ui.onNodeWithContentDescription("Voice input").assertIsNotEnabled()
        ui.runOnIdle { active = true }
        ui.onNodeWithContentDescription("Add attachments or choose model").performClick()
        ui.onNodeWithText("Photos").assertIsDisplayed()
        ui.runOnIdle { active = false }; ui.onNodeWithText("Photos").assertDoesNotExist()
        ui.runOnIdle { active = true }; input.performTextInput("Still editable")
        assertEquals("Still editable",state.draft); assertEquals(0,sent); assertTrue(errors.isEmpty())
    }
    @Test fun attachmentMenuDismissalPreservesFullSoftwareImeAndSelection() {
        Assume.assumeTrue("Full software IME test is explicitly requested by the host",InstrumentationRegistry.getArguments().getString("fullIme") == "true")
        // Exercise a real touch before semantic text editing; semantics alone need not open an OS IME.
        input.performTouchInput { click() }
        // Cycle 40 observed the stylus menu offering Show on-screen keyboard. Use that
        // normal menu action, not global IME settings; the toolbar alone is never a pass.
        val optionsDescription = device.wait(Until.findObject(By.desc("More stylus options")),1_000)?.contentDescription
            ?: device.wait(Until.findObject(By.desc("Open more keyboard options")),1_000)?.contentDescription
        optionsDescription?.let { description ->
            if(!fullKeyboardVisible()) {
                keyboardEvidence("physical-keyboard-toolbar")
                // Re-resolve after hierarchy capture, which may refresh the accessibility tree.
                val currentOptions = device.findObject(By.desc(description))
                    ?: throw AssertionError("Observed keyboard toolbar disappeared")
                currentOptions.click()
                val showKeyboard = device.wait(Until.findObject(By.text("Show on-screen keyboard")),2_000)
                    ?: throw AssertionError("Gboard did not offer its full on-screen keyboard")
                showKeyboard.click()
            }
        }
        try { ui.waitUntil(10_000) { fullKeyboardVisible() } } catch(failure: Throwable) {
            shot("full-ime-failed")
            device.dumpWindowHierarchy(File(outputDirectory(),"composer-full-ime-failed-hierarchy.xml"))
            File(outputDirectory(),"composer-full-ime-failed-system.txt").writeText(
                device.executeShellCommand("dumpsys input_method").lineSequence().filter { line ->
                    listOf("mCurMethodId","mInputShown","mShowRequested","mImeWindowVis","mCurFocusedWindow","mCurAttribute","mServedView","mIsInteractive").any(line::contains)
                }.joinToString("\n"))
            val detail = ui.runOnIdle {
                val decor = ui.activity.window.decorView
                val insets = ViewCompat.getRootWindowInsets(decor)
                "visible=${insets?.isVisible(WindowInsetsCompat.Type.ime())}, bottom=${insets?.getInsets(WindowInsetsCompat.Type.ime())?.bottom}, height=${decor.height}, density=${ui.activity.resources.displayMetrics.density}"
            }
            throw AssertionError("Full software IME not shown: $detail",failure)
        }
        input.performTextInput("Synthetic keyboard draft"); input.performTextInputSelection(TextRange(10))
        ui.waitUntil(5_000) { fullKeyboardVisible() }
        val keyboardTop = ui.runOnIdle {
            val decor = ui.activity.window.decorView
            decor.height - ViewCompat.getRootWindowInsets(decor)!!.getInsets(WindowInsetsCompat.Type.ime()).bottom
        }
        assertTrue("Full composer stays above the software keyboard",ui.onNodeWithTag("Floating composer").fetchSemanticsNode().boundsInWindow.bottom <= keyboardTop + 1f)
        keyboardEvidence("full-ime-selection")
        ui.onNodeWithContentDescription("Add attachments or choose model").performClick()
        assertTrue("Menu does not steal the full IME",fullKeyboardVisible()); assertSelection(TextRange(10))
        shot("full-ime-attachment-menu")
        device.pressBack(); ui.onNodeWithText("Files").assertDoesNotExist()
        assertTrue("Dismissal keeps the full software IME",fullKeyboardVisible()); input.assertIsFocused(); assertSelection(TextRange(10))
        shot("full-ime-menu-dismissed")
    }
}
