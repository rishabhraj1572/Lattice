package app.lattice

import android.content.Context
import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import app.lattice.data.*
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Rendered visual acceptance against the isolated fixture; never use an account profile. */
@RunWith(AndroidJUnit4::class)
class VisualAcceptanceTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private lateinit var vm: ChatViewModel
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val device get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val large get() = InstrumentationRegistry.getArguments().getString("largeText") == "true"
    private val profile = ServerProfile(id = "visual-${java.util.UUID.randomUUID()}",name = "Visual acceptance · synthetic",url = "http://10.0.2.2:4103",allowLocalHttp = true)
    private fun call(path: String,vararg fields: Pair<String,JsonElement>) = runBlocking { OpenCodeApi(profile).call(path,"POST",obj(*fields),scoped = false) }
    private fun waitFor(check: () -> Boolean) = ui.waitUntil(20_000,check)
    private fun shot(name: String) {
        ui.waitForIdle(); device.waitForIdle(); Thread.sleep(600)
        val dir = File(context.getExternalFilesDir(null),"screenshots").apply { mkdirs() }
        assertTrue(device.takeScreenshot(File(dir,"${if(large) "large" else "standard"}-$name.png")))
    }
    private fun keyboard(field: String = "Message input") {
        val input = ui.onNodeWithContentDescription(field)
        if(!input.fetchSemanticsNode().config.getOrElse(SemanticsProperties.Focused) { false }) input.performClick()
        ui.runOnIdle {
            (ui.activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                .showSoftInput(ui.activity.currentFocus,InputMethodManager.SHOW_IMPLICIT)
        }
        // Gboard's floating stylus/accessory toolbar also reports IME visible. It
        // is not evidence that the app fits above an actual software keyboard.
        var inset = 0
        var height = 0
        val density = context.resources.displayMetrics.density
        waitFor {
            var visible = false
            ui.runOnIdle {
                val decor = ui.activity.window.decorView
                val insets = ViewCompat.getRootWindowInsets(decor)
                inset = insets?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
                height = decor.height
                visible = insets?.isVisible(WindowInsetsCompat.Type.ime()) == true
            }
            visible && inset >= 180 * density && inset >= height * 0.2f
        }
        val bottom = ui.onNodeWithContentDescription(field).fetchSemanticsNode().boundsInWindow.bottom
        assertTrue("Focused input must remain above the full IME",bottom <= height - inset + 4 * density)
        println("Full software IME verified: inset=${inset}px, window=${height}px, density=$density, inputBottom=${bottom}px")
    }
    @Before fun setup() {
        call("/test/reset")
        vm = ViewModelProvider(ui.activity)[ChatViewModel::class.java]
        waitFor { vm.state.value.ready }
        ui.runOnIdle { vm.taskNotifications(false); vm.selectProfile(profile,true); vm.theme("Light"); vm.textSize("Default"); vm.displayName("") }
        waitFor { vm.state.value.connected && !vm.state.value.loading && vm.state.value.profile?.id == profile.id }
        ui.runOnIdle { vm.newChat() }
    }
    @After fun cleanup() { call("/test/release"); device.pressBack() }
    @Test fun keyboardThemesHistoryAndActivity() {
        if(large) assertTrue(context.resources.configuration.fontScale >= 1.4f)
        shot("home-light")
        ui.onNodeWithContentDescription("Work mode").performClick()
        ui.onNodeWithText("Work with AI").assertIsDisplayed(); shot("work-home")
        ui.onNodeWithContentDescription("Chat mode").performClick()
        ui.onNodeWithContentDescription("Open history").performClick(); shot("sidebar-light")
        ui.onNodeWithContentDescription("Settings").performClick()
        ui.onNodeWithText("Local profile").assertIsDisplayed(); shot("settings")
        ui.onNodeWithText("Appearance").performClick(); shot("appearance")
        ui.onNodeWithText("Done").performClick()
        ui.onNodeWithContentDescription("Close settings").performClick()
        ui.runOnIdle { vm.openSession(vm.state.value.sessions.first { it.id == "ses_fixture_001" }) }
        waitFor { !vm.state.value.loading && vm.state.value.messages.size == 2 }
        ui.onNodeWithContentDescription("Conversation messages").performScrollToIndex(0)
        shot("code")
        ui.onNodeWithContentDescription("Conversation options").performClick(); shot("conversation-menu")
        device.pressBack()
        ui.runOnIdle { vm.newChat() }
        ui.onNodeWithContentDescription("Message input").performTextInput("An unsent synthetic draft for keyboard layout")
        keyboard()
        ui.onNodeWithContentDescription("Send message").assertIsDisplayed()
        ui.onNodeWithContentDescription("Chat mode").assertIsDisplayed()
        shot("keyboard-light")
        device.pressBack()
        ui.runOnIdle { vm.theme("Dark") }
        shot("home-dark")
        keyboard(); ui.onNodeWithContentDescription("Send message").assertIsDisplayed(); shot("keyboard-dark")
        device.pressBack()
        ui.onNodeWithContentDescription("Open history").performClick()
        ui.onNodeWithContentDescription("Conversation history").assertIsDisplayed(); shot("history-dark")
        ui.onNodeWithContentDescription("Close history").performClick()
        ui.runOnIdle { vm.newChat(); vm.theme("Light") }
        call("/test/config","scenario" to "activity".j(),"holdPhases" to JsonArray(listOf("reasoning".j(),"tool".j())))
        ui.runOnIdle { vm.selectMode(ConversationMode.Work); vm.draft("Synthetic visual activity demonstration"); vm.send() }
        waitFor { vm.state.value.messages.any { m -> m.blocks.any { it.type == "reasoning" && it.text.contains("not hidden reasoning.") } } }
        ui.onNodeWithContentDescription("Response activity details").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,"Collapsed")); shot("thinking-collapsed")
        ui.onNodeWithContentDescription("Response activity details").performClick()
        ui.onNodeWithText("Provider-exposed summary").assertIsDisplayed(); shot("thinking-expanded")
        ui.onNodeWithContentDescription("Response activity details").performClick()
        call("/test/release","phase" to "reasoning".j())
        waitFor { vm.state.value.messages.any { m -> m.blocks.any { it.type == "tool" && it.status == "running" } } }
        ui.onNodeWithContentDescription("Show tool details").performClick(); shot("tool-running")
        call("/test/release","phase" to "tool".j())
        waitFor { !vm.state.value.busy && vm.state.value.messages.any { it.text.contains("ready for testing.") } }
        shot("activity-complete")
        ui.onNodeWithContentDescription("Response activity details").performClick()
        ui.onNodeWithText("Provider-exposed summary").assertIsDisplayed(); shot("completed-thinking-expanded")
        ui.onNodeWithContentDescription("Response activity details").performClick()
        // The fixture seeds this pending request independently of policy; show it in Chat.
        runBlocking { OpenCodeApi(profile).apply { connect() }.call("/api/session/ses_fixture_003","PATCH",obj(
            "metadata" to ConversationPolicy.metadata(obj(),ConversationMode.Chat),
            "permissions" to ConversationPolicy.rules(ConversationMode.Chat,Engine.V2))) }
        ui.runOnIdle { vm.refreshHistory() }
        waitFor { vm.state.value.sessions.any { it.id == "ses_fixture_003" && it.mode == "Chat" && it.policyVerified } }
        ui.runOnIdle { vm.openSession(vm.state.value.sessions.first { it.id == "ses_fixture_003" }) }
        waitFor { !vm.state.value.loading && vm.state.value.forms.isNotEmpty() }
        assertEquals(ConversationMode.Chat,vm.state.value.mode)
        ui.onNodeWithText("Deny").assertIsDisplayed()
        ui.onNodeWithText("Once").assertDoesNotExist()
        ui.onNodeWithText("Always allow").assertIsDisplayed(); shot("approval")
        ui.onNodeWithText("Always allow").performClick(); waitFor { vm.state.value.approvals.none { it.sessionId == "ses_fixture_003" } }
        ui.onNodeWithText("Plan your next step").performClick()
        ui.onNodeWithContentDescription("Form field goal").performTextInput("Synthetic visual form")
        keyboard("Form field goal")
        val requestBounds = ui.onNodeWithContentDescription("Pending requests").fetchSemanticsNode().boundsInWindow
        val appBarBottom = ui.onNodeWithContentDescription("Open history").fetchSemanticsNode().boundsInWindow.bottom
        assertTrue("Pending requests must not overlap the app/status bars",requestBounds.top >= appBarBottom)
        shot("form-input-keyboard")
        ui.onNodeWithText("Submit").performScrollTo().assertIsDisplayed(); shot("form-keyboard")
    }
}
