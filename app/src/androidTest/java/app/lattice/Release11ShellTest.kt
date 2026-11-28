package app.lattice

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import app.lattice.data.*
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*

/** Complete application shell against synthetic loopback, never app.lattice data. */
class Release11ShellTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val profile = ServerProfile(id = "release11-${UUID.randomUUID()}",name = "v1.1 synthetic",url = "http://10.0.2.2:4103",allowLocalHttp = true)
    private lateinit var vm: ChatViewModel
    private fun control(path: String,value: JsonObject = obj()) = runBlocking { OpenCodeApi(profile).call("/test/$path","POST",value,scoped = false) }
    private fun waitFor(check: () -> Boolean) = ui.waitUntil(25_000,check)
    private fun shot(name: String) {
        ui.waitForIdle()
        val device = UiDevice.getInstance(instrumentation)
        // Activity/window transitions run outside Compose's frame clock.
        device.waitForIdle(2_000)
        val file = File(context.getExternalFilesDir(null),"release-1.1-shell/$name.png").apply { parentFile!!.mkdirs() }
        assertTrue(device.takeScreenshot(file))
    }
    @Before fun setup() {
        assertEquals("app.lattice.debug",context.packageName)
        control("reset")
        vm = ViewModelProvider(ui.activity)[ChatViewModel::class.java]
        waitFor { vm.state.value.ready }
        ui.runOnIdle { vm.taskNotifications(false); vm.selectProfile(profile,true); vm.theme("Light"); vm.textSize("Default") }
        waitFor { vm.state.value.connected && !vm.state.value.loading && !vm.state.value.historyLoading && vm.state.value.sessions.isNotEmpty() && vm.state.value.profile?.id == profile.id }
        val rows = (1..20).map {
            val text = "Synthetic message $it\nReadable example content.\nA final readable line."
            val content = if(it % 2 == 0) obj("content" to JsonArray(listOf(obj("type" to "text".j(),"text" to text.j())))) else obj("text" to text.j())
            JsonObject(obj("id" to "release11-$it".j(),"type" to (if(it % 2 == 0) "assistant" else "user").j(),
                "time" to obj("created" to JsonPrimitive(1_000L+it*100),"completed" to JsonPrimitive(1_050L+it*100))) + content)
        }
        control("update",obj("sessionID" to "ses_fixture_000".j(),"messages" to JsonArray(rows)))
        ui.runOnIdle { vm.openSession(vm.state.value.sessions.single { it.id == "ses_fixture_000" }) }
        waitFor { !vm.state.value.loading && vm.state.value.messages.size == 20 }
        ui.runOnIdle {
            vm.selectMode(ConversationMode.Chat); vm.draft("")
            WindowInsetsControllerCompat(ui.activity.window,ui.activity.window.decorView).hide(WindowInsetsCompat.Type.ime())
        }
        waitFor { ViewCompat.getRootWindowInsets(ui.activity.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime()) == false }
    }
    private fun geometry(label: String) {
        ui.waitForIdle()
        val fade = ui.onNodeWithTag("Conversation bottom fade").fetchSemanticsNode().boundsInRoot
        val composer = ui.onNodeWithTag("Floating composer").fetchSemanticsNode().boundsInRoot
        val density = context.resources.displayMetrics.density
        // 20.dp transition ends at the measured column top; composer surface
        // follows its 8.dp top padding. The whole surface is in the solid region.
        assertEquals(28f*density,composer.top-fade.top,3f)
        assertTrue(composer.bottom <= fade.bottom)
        try {
            waitFor { runCatching { ui.onNodeWithText("Synthetic message 20",substring = true).assertIsDisplayed(); true }.getOrDefault(false) }
        } catch(x: Throwable) { shot("$label-tail-timeout"); throw x }
        val copies = ui.onAllNodesWithContentDescription("Copy message").fetchSemanticsNodes()
        assertTrue(copies.isNotEmpty()); assertTrue(copies.last().boundsInRoot.bottom <= fade.top+2f)
        File(context.getExternalFilesDir(null),"release-1.1-shell/geometry.txt").apply { parentFile!!.mkdirs() }
            .appendText("$label fade=$fade composer=$composer\n")
        shot(label)
    }
    @Test fun fadeFollowsRealComposerKeyboardAndThemeWithoutCoveringTail() {
        geometry("shell-light-short")
        val originalBottom = ui.onNodeWithTag("Floating composer").fetchSemanticsNode().boundsInRoot.bottom
        ui.onNodeWithContentDescription("Message input").performTouchInput { click() }
        ui.onNodeWithContentDescription("Message input").performTextInput("A growing draft\nSecond line\nThird line\nFourth line")
        try {
            waitFor { (ViewCompat.getRootWindowInsets(ui.activity.window.decorView)?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0) > 150*context.resources.displayMetrics.density }
        } catch(x: Throwable) {
            shot("keyboard-inset-timeout")
            File(context.getExternalFilesDir(null),"release-1.1-shell/keyboard-inset-timeout.txt")
                .writeText("insets=${ViewCompat.getRootWindowInsets(ui.activity.window.decorView)}\n" + UiDevice.getInstance(instrumentation).executeShellCommand("dumpsys input_method"))
            throw x
        }
        assertTrue("Docked keyboard must move the composer",ui.onNodeWithTag("Floating composer").fetchSemanticsNode().boundsInRoot.bottom < originalBottom-150*context.resources.displayMetrics.density)
        geometry("shell-light-keyboard-multiline")
        UiDevice.getInstance(instrumentation).pressBack()
        waitFor { ViewCompat.getRootWindowInsets(ui.activity.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime()) == false }
        geometry("shell-light-multiline")
        ui.runOnIdle { vm.theme("Dark") }
        geometry("shell-dark-multiline")
        ui.runOnIdle { vm.draft("") }
        geometry("shell-dark-short")
        ui.onNodeWithContentDescription("Conversation messages").performTouchInput { swipeDown() }
        ui.onNodeWithContentDescription("Jump to latest").assertIsDisplayed().performClick()
        geometry("shell-dark-after-jump")
    }
    @Test fun recreationAndBackgroundResumeKeepSelectedHistoryAndItsDraft() {
        val id = vm.state.value.current!!.id
        ui.runOnIdle { vm.draft("v1.1 same conversation draft") }
        val old = ui.activity
        instrumentation.runOnMainSync { old.recreate() }
        waitFor { ui.activity !== old && ui.activity.lifecycle.currentState == Lifecycle.State.RESUMED }
        assertSame(vm,ViewModelProvider(ui.activity)[ChatViewModel::class.java])
        assertEquals(id,vm.state.value.current?.id); assertEquals("v1.1 same conversation draft",vm.state.value.draft)
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        assertEquals(id,vm.state.value.current?.id); assertEquals("v1.1 same conversation draft",vm.state.value.draft)
        ui.onNodeWithContentDescription("Message input").assertIsDisplayed()
        ui.onNodeWithText("v1.1 same conversation draft").assertIsDisplayed()
        shot("same-chat-after-recreation-and-background")
    }
}
