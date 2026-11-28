package app.lattice

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import app.lattice.data.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** New shell behavior, using only the isolated synthetic fixture. */
@RunWith(AndroidJUnit4::class)
class RedesignUiTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private lateinit var vm: ChatViewModel
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val device get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val profile = ServerProfile(id = "redesign-${java.util.UUID.randomUUID()}",name = "Redesign · synthetic",url = "http://10.0.2.2:4103",allowLocalHttp = true)
    private fun waitFor(check: () -> Boolean) = ui.waitUntil(20_000,check)
    @Before fun setup() {
        runBlocking { OpenCodeApi(profile).call("/test/reset","POST",scoped = false) }
        vm = ViewModelProvider(ui.activity)[ChatViewModel::class.java]
        waitFor { vm.state.value.ready }
        ui.runOnIdle { vm.taskNotifications(false); vm.selectProfile(profile,true); vm.theme("Light"); vm.textSize("Default"); vm.displayName("") }
        waitFor { vm.state.value.connected && !vm.state.value.loading && vm.state.value.sessions.size == 240 }
        ui.runOnIdle { vm.newChat() }
    }
    @After fun cleanup() {
        runBlocking { OpenCodeApi(profile).call("/test/release","POST",scoped = false) }
        ui.runOnIdle { vm.displayName(""); vm.textSize("Default"); vm.theme("Light") }
    }
    @Test fun homeModeComposerAndVoiceConsentRemainReal() {
        ui.onNodeWithContentDescription("Chat mode").assertIsSelected()
        ui.onNodeWithText("Ask anything").assertIsDisplayed()
        ui.onNodeWithContentDescription("Work mode").performClick()
        ui.onNodeWithText("Work with AI").assertIsDisplayed()
        ui.onNodeWithContentDescription("Voice input").performClick()
        ui.onNodeWithText("Dictate with Android").assertIsDisplayed()
        ui.onNodeWithText("Cancel").performClick()
        assertTrue(vm.state.value.draft.isEmpty())
        val field = ui.onNodeWithContentDescription("Message input")
        val original = field.fetchSemanticsNode().boundsInRoot.height
        field.performTextInput("First synthetic line\nSecond line\nThird line\nFourth line")
        assertTrue(field.fetchSemanticsNode().boundsInRoot.height > original)
        ui.onNodeWithContentDescription("Send message").assertIsDisplayed()
        ui.onNodeWithContentDescription("Voice input").assertDoesNotExist()
        assertNull(vm.state.value.current)
    }
    @Test fun sidebarEdgeGestureAndBackPreserveDraft() {
        ui.runOnIdle { vm.draft("Unsent synthetic gesture draft") }
        // Phase 4 deliberately leaves Android's back-gesture strip to the system.
        // Start inside the adjacent app-owned opening strip, not the old 2px edge.
        val openingX = ui.runOnIdle {
            val density = ui.activity.resources.displayMetrics.density
            val systemBack = ViewCompat.getRootWindowInsets(ui.activity.window.decorView)
                ?.getInsets(WindowInsetsCompat.Type.systemGestures())?.left ?: 0
            maxOf(systemBack.toFloat(),24f * density) + 18f * density
        }
        ui.onRoot().performTouchInput { swipe(Offset(openingX,height * .45f),Offset(width * .72f,height * .45f),600) }
        ui.onNodeWithContentDescription("Conversation history").assertIsDisplayed()
        ui.onNodeWithContentDescription("Close history").assertIsDisplayed()
        device.pressBack()
        ui.onNodeWithContentDescription("Conversation history").assertDoesNotExist()
        assertEquals("Unsent synthetic gesture draft",vm.state.value.draft)
        ui.onNodeWithContentDescription("Open history").performClick()
        ui.onNodeWithText("See all…").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Conversation history").performScrollToIndex(100)
        ui.onNodeWithContentDescription("Close history").performClick()
        assertEquals("Unsent synthetic gesture draft",vm.state.value.draft)
    }
    @Test fun groupedSettingsSaveOnlyLocalProfileAndRetainPreferences() {
        ui.onNodeWithContentDescription("Open history").performClick()
        ui.onNodeWithContentDescription("Settings").performClick()
        ui.onNodeWithText("Local profile").assertIsDisplayed()
        ui.onNodeWithContentDescription("Edit local profile").performClick()
        ui.onNode(hasText("Display name") and hasSetTextAction()).performTextInput("Synthetic Tester")
        ui.onNodeWithText("Save").performClick()
        waitFor { runBlocking { (context.applicationContext as LatticeApplication).settings.string("displayName") == "Synthetic Tester" } }
        ui.onNodeWithText("Synthetic Tester").assertIsDisplayed()
        ui.onNodeWithText("Appearance").performClick()
        ui.onNodeWithText("Large").performClick()
        ui.onNodeWithText("Dark").performClick()
        ui.onNodeWithText("Done").performClick()
        ui.onNodeWithContentDescription("Close settings").performClick()
        ui.onNodeWithContentDescription("Open history").performClick()
        ui.onNodeWithContentDescription("Settings").performClick()
        ui.onNodeWithText("Synthetic Tester").assertIsDisplayed()
        ui.onNodeWithText("Appearance").performClick()
        ui.onNodeWithText("Large").assertIsSelected()
        ui.onNode(hasText("Dark") and isSelectable()).assertIsSelected()
        ui.onNodeWithText("Done").performClick()
        assertEquals(profile.id,vm.state.value.profile?.id)
        assertEquals("Synthetic Tester",vm.state.value.displayName)
        ui.onNodeWithContentDescription("Close settings").performClick()
    }
    @Test fun foreignConversationActionsLoadTheirOwnSessionAndDeleteRequiresConfirmation() {
        fun menu() {
            ui.onNodeWithContentDescription("Open history").performClick()
            ui.onNodeWithContentDescription("Options for Code, tables & streaming").performClick()
        }
        ui.runOnIdle { vm.openSession(vm.state.value.sessions.first { it.id == "ses_fixture_000" }) }
        waitFor { !vm.state.value.loading && vm.state.value.messages.size == 2 }
        menu()
        ui.onNodeWithText("Find in chat").performClick()
        waitFor { vm.state.value.current?.id == "ses_fixture_001" && !vm.state.value.loading }
        ui.onNodeWithText("Find in chat").assertIsDisplayed().performTextInput("StateFlow")
        ui.onNodeWithText("1 matching message").assertIsDisplayed()
        ui.onNodeWithContentDescription("Close find").performClick()
        ui.runOnIdle { vm.openSession(vm.state.value.sessions.first { it.id == "ses_fixture_000" }) }
        waitFor { !vm.state.value.loading && vm.state.value.current?.id == "ses_fixture_000" }
        menu(); ui.onNodeWithText("Uploaded files").performClick()
        waitFor { vm.state.value.current?.id == "ses_fixture_001" && !vm.state.value.loading }
        ui.onNodeWithText("No uploaded files in this conversation.").assertIsDisplayed()
        device.pressBack()
        ui.onNodeWithContentDescription("Conversation options").performClick()
        ui.onNodeWithText("Delete",useUnmergedTree = true).performClick()
        ui.onNodeWithText("Delete this conversation?").assertIsDisplayed()
        ui.onNodeWithText("Cancel").performClick()
        assertEquals(240,vm.state.value.sessions.size)
        assertEquals("ses_fixture_001",vm.state.value.current?.id)
    }
}
