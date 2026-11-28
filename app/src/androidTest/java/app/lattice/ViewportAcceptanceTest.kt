package app.lattice

import android.content.Context
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.lattice.data.*
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Host changes and restores the emulator viewport; only isolated synthetic data. */
@RunWith(AndroidJUnit4::class)
class ViewportAcceptanceTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val device get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val label get() = InstrumentationRegistry.getArguments().getString("viewport") ?: "viewport"
    private fun output() = File(InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        ?: File(context.getExternalFilesDir(null),"phase3-viewports").path).apply { mkdirs() }
    private val profile = ServerProfile(id = "viewport-${java.util.UUID.randomUUID()}",name = "Viewport · synthetic",url = "http://10.0.2.2:4103",allowLocalHttp = true)
    @Before fun enforceOrientation() {
        val expected = if(label == "landscape") Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
        if(label == "landscape") device.setOrientationLeft() else device.setOrientationNatural()
        ui.waitUntil(15_000) { context.resources.configuration.orientation == expected }
    }
    private fun shot(name: String) {
        ui.waitForIdle(); device.waitForIdle(); Thread.sleep(350)
        val file = File(output(),"$label-$name.png")
        assertTrue(device.takeScreenshot(file))
        val dimensions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath,dimensions)
        if(label == "landscape") assertTrue("Landscape evidence must be wider than tall",dimensions.outWidth > dimensions.outHeight)
        else assertTrue("Portrait evidence must be taller than wide",dimensions.outHeight > dimensions.outWidth)
        File(output(),"$label-$name-viewport.txt").writeText("width=${dimensions.outWidth}\nheight=${dimensions.outHeight}\nfontScale=${context.resources.configuration.fontScale}\norientation=${context.resources.configuration.orientation}\n")
    }
    private fun fullKeyboardVisible(): Boolean = ui.runOnIdle {
        val decor = ui.activity.window.decorView
        val insets = ViewCompat.getRootWindowInsets(decor)
        val bottom = insets?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
        insets?.isVisible(WindowInsetsCompat.Type.ime()) == true && bottom >= 180 * context.resources.displayMetrics.density && bottom >= decor.height * .2f
    }
    private fun showFullKeyboard() {
        fun trace(stage: String) {
            val input = ui.onNodeWithContentDescription("Message input").fetchSemanticsNode()
            val add = ui.onNodeWithContentDescription("Add attachments or choose model").fetchSemanticsNode()
            val composer = ui.onNodeWithTag("Floating composer").fetchSemanticsNode()
            val menuCount = ui.onAllNodesWithText("Files").fetchSemanticsNodes().size
            File(output(),"$label-keyboard-touch-trace.txt").appendText(
                "$stage\ninputRoot=${input.boundsInRoot}\ninputWindow=${input.boundsInWindow}\naddRoot=${add.boundsInRoot}\naddWindow=${add.boundsInWindow}\ncomposer=${composer.boundsInWindow}\nattachmentMenus=$menuCount\nfullIme=${fullKeyboardVisible()}\n\n")
        }
        trace("before-input-touch")
        ui.onNodeWithContentDescription("Message input").performTouchInput { click() }
        trace("after-input-touch")
        if(ui.onAllNodesWithText("Files").fetchSemanticsNodes().isNotEmpty()) {
            shot("unexpected-attachment-menu")
            File(output(),"$label-unexpected-attachment-menu-semantics.txt").writeText(ui.onRoot(useUnmergedTree = true).printToString())
            throw AssertionError("Touching the message input unexpectedly opened the attachment menu; see retained touch geometry")
        }
        ui.runOnIdle { (ui.activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(ui.activity.currentFocus,InputMethodManager.SHOW_IMPLICIT) }
        device.wait(Until.findObject(By.desc("Open more keyboard options")),1_000)?.let { options ->
            if(!fullKeyboardVisible()) {
                options.click()
                val showKeyboard = device.wait(Until.findObject(By.text("Show on-screen keyboard")),2_000)
                    ?: throw AssertionError("Gboard did not offer its full on-screen keyboard")
                showKeyboard.click()
            }
        }
        ui.waitUntil(15_000) { fullKeyboardVisible() }
        ui.onNodeWithText("Files").assertDoesNotExist()
    }
    private fun assertSettledKeyboardLayout() {
        var height = 0; var inset = 0
        val density = context.resources.displayMetrics.density
        ui.waitUntil(15_000) {
            var visible = false
            ui.runOnIdle {
                val decor = ui.activity.window.decorView
                val insets = ViewCompat.getRootWindowInsets(decor)
                height = decor.height; inset = insets?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
                visible = insets?.isVisible(WindowInsetsCompat.Type.ime()) == true
            }
            visible && inset >= 180 * density && inset >= height * .2f
        }
        ui.waitForIdle(); device.waitForIdle(); Thread.sleep(700); ui.waitForIdle()
        val composer = ui.onNodeWithTag("Floating composer").fetchSemanticsNode().boundsInWindow
        val input = ui.onNodeWithContentDescription("Message input").fetchSemanticsNode().boundsInWindow
        val header = ui.onNodeWithContentDescription("Work mode").fetchSemanticsNode().boundsInWindow
        println("Settled $label: composer=$composer input=$input header=$header height=$height IME=$inset density=$density")
        assertTrue("Composer above full software IME",composer.bottom <= height - inset + 4 * density)
        assertTrue("Whole settled composer below header: composer=$composer header=$header",composer.top >= header.bottom)
        assertTrue("Message input is within the visible composer",input.top >= composer.top && input.bottom <= composer.bottom)
        ui.onNodeWithContentDescription("Send message").assertIsDisplayed()
        ui.onNodeWithText("Files").assertDoesNotExist()
        File(output(),"$label-keyboard-geometry.txt").appendText("composer=$composer\ninput=$input\nheader=$header\nheight=$height\nime=$inset\ndensity=$density\n\n")
    }
    @After fun cleanup() {
        try {
            val metrics = runBlocking { OpenCodeApi(profile).call("/test/metrics",scoped = false).o() }
            File(output(),"$label-summary.txt").writeText("syntheticPromptRuns=${metrics["phases"].a().size}\n")
            assertTrue("Viewport navigation never submits a prompt",metrics["phases"].a().isEmpty())
        } finally {
            try { runBlocking { OpenCodeApi(profile).call("/test/release","POST",obj(),scoped = false) } }
            finally { device.unfreezeRotation() }
        }
        device.pressBack()
    }
    @Test fun homeComposerSidebarSettingsAndMenuRemainReachable() {
        runBlocking { OpenCodeApi(profile).call("/test/reset","POST",obj(),scoped = false) }
        val vm = ViewModelProvider(ui.activity)[ChatViewModel::class.java]
        ui.waitUntil(20_000) { vm.state.value.ready }
        ui.runOnIdle { vm.taskNotifications(false); vm.selectProfile(profile,true); vm.theme("Light"); vm.textSize("Default"); vm.displayName("") }
        ui.waitUntil(20_000) { vm.state.value.connected && !vm.state.value.loading && vm.state.value.profile?.id == profile.id }
        ui.runOnIdle { vm.newChat() }
        if(label == "large-font") assertEquals("Actual system font scale is 1.5x",1.5f,context.resources.configuration.fontScale,.02f)
        ui.onNodeWithContentDescription("Chat mode").assertIsDisplayed()
        ui.onNodeWithContentDescription("Voice input").assertIsDisplayed()
        shot("home")
        ui.onNodeWithContentDescription("Work mode").performClick()
        ui.onNodeWithText("Work with AI").assertIsDisplayed(); shot("work-home")
        showFullKeyboard()
        ui.onNodeWithContentDescription("Message input").performTextInput("A synthetic multiline draft\nSecond line\nThird line\nFourth line\nFifth line")
        ui.onNodeWithContentDescription("Send message").assertIsDisplayed()
        assertSettledKeyboardLayout()
        shot("composer-expanded")
        val expandedHeader = ui.onNodeWithContentDescription("Work mode").fetchSemanticsNode().boundsInWindow
        val suggestion = ui.onNodeWithText("Explore a project").fetchSemanticsNode().boundsInWindow
        if(suggestion.height > 0) assertTrue("Visible suggestion below header",suggestion.top >= expandedHeader.bottom)
        ui.onNodeWithContentDescription("Message input").performTextReplacement("Synthetic keyboard draft")
        showFullKeyboard()
        assertSettledKeyboardLayout()
        ui.onNodeWithContentDescription("Send message").assertIsDisplayed(); shot("keyboard")
        device.pressBack()
        ui.onNodeWithContentDescription("Open history").performClick(); shot("sidebar")
        ui.onNodeWithContentDescription("Settings").performClick()
        ui.onNodeWithText("Local profile").assertIsDisplayed(); shot("settings")
        ui.onNodeWithText("Reconnect").performScrollTo().assertIsDisplayed(); shot("settings-scrolled")
        ui.onNodeWithContentDescription("Close settings").performClick()
        ui.runOnIdle { vm.openSession(vm.state.value.sessions.first { it.id == "ses_fixture_001" }) }
        ui.waitUntil(20_000) { !vm.state.value.loading && vm.state.value.messages.size == 2 }
        shot("conversation")
        ui.onNodeWithContentDescription("Conversation messages").performScrollToNode(hasContentDescription("Regenerate response"))
        ui.onNodeWithContentDescription("Regenerate response").assertIsDisplayed()
        // Semantic scrolling knows the full list viewport, not floating overlays.
        // Prove actual finger reachability in the unobscured region before testing
        // the same strict bounds; do not click through an overlay semantically.
        val geometry = File(output(),"$label-message-actions-geometry.txt")
        val density = context.resources.displayMetrics.density
        var swipes = 0
        while(true) {
            val action = ui.onNodeWithContentDescription("Regenerate response").fetchSemanticsNode().boundsInWindow
            val composer = ui.onNodeWithTag("Floating composer").fetchSemanticsNode().boundsInWindow
            val header = ui.onNodeWithContentDescription("Conversation controls").fetchSemanticsNode().boundsInWindow
            geometry.appendText("swipes=$swipes\naction=$action\nheader=$header\ncomposer=$composer\n\n")
            if(action.top >= header.bottom && action.bottom <= composer.top || swipes == 4) break
            val listBounds = ui.onNodeWithContentDescription("Conversation messages").fetchSemanticsNode().boundsInWindow
            val safeTop = header.bottom + 8 * density
            val safeBottom = composer.top - 8 * density
            assertTrue("Unobscured conversation has room for a real gesture",safeBottom - safeTop > 48 * density)
            val delta = (action.center.y - (safeTop + safeBottom) / 2).coerceIn(-(safeBottom-safeTop)*.7f,(safeBottom-safeTop)*.7f)
            val start = if(delta > 0) safeBottom else safeTop
            ui.onNodeWithContentDescription("Conversation messages").performTouchInput {
                swipe(Offset(listBounds.width * .8f,start - listBounds.top),
                    Offset(listBounds.width * .8f,start - delta - listBounds.top),600)
            }
            ui.waitForIdle()
            swipes++
        }
        val action = ui.onNodeWithContentDescription("Regenerate response").fetchSemanticsNode().boundsInWindow
        val composer = ui.onNodeWithTag("Floating composer").fetchSemanticsNode().boundsInWindow
        val header = ui.onNodeWithContentDescription("Conversation controls").fetchSemanticsNode().boundsInWindow
        assertTrue("Reachable message actions are below the floating header",action.top >= header.bottom)
        assertTrue("Reachable message actions are above the floating composer",action.bottom <= composer.top)
        ui.onAllNodesWithContentDescription("More message actions").onLast().performTouchInput { click() }
        ui.onNodeWithText("Share text").assertIsDisplayed(); shot("message-actions")
        device.pressBack()
        ui.onNodeWithContentDescription("Conversation options").performClick(); shot("menu")
        ui.onNodeWithText("Delete",useUnmergedTree = true).performScrollTo().assertIsDisplayed(); shot("menu-scrolled")
        device.pressBack()
    }
}
