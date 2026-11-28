package app.lattice

import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import android.util.Base64
import androidx.core.content.FileProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import app.lattice.data.*
import java.io.File
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Complete MainActivity, real HTTP/SSE and synthetic pixels in the isolated debug UID. */
@RunWith(AndroidJUnit4::class)
class Phase5ShellTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val device get() = UiDevice.getInstance(instrumentation)
    private val profile = ServerProfile(id = "p5-shell-${UUID.randomUUID()}",name = "P5 shell · synthetic",url = "http://10.0.2.2:4103",allowLocalHttp = true)
    private lateinit var vm: ChatViewModel
    private val files = mutableListOf<File>()
    private fun control(path: String,value: JsonObject = obj()) = runBlocking { OpenCodeApi(profile).call("/test/$path","POST",value,scoped = false) }
    private fun metrics() = runBlocking { OpenCodeApi(profile).call("/test/metrics",scoped = false).o() }
    private fun waitFor(check: () -> Boolean) = ui.waitUntil(25_000,check)
    private fun output() = File(context.getExternalFilesDir(null),"phase5-shell").apply { mkdirs() }
    private fun shot(name: String) {
        ui.waitForIdle(); device.waitForIdle(); SystemClock.sleep(300)
        assertTrue(device.takeScreenshot(File(output(),"$name.png")))
    }
    @Before fun setup() {
        assertEquals("app.lattice.debug",context.packageName); control("reset")
        vm = ViewModelProvider(ui.activity)[ChatViewModel::class.java]
        waitFor { vm.state.value.ready }
        ui.runOnIdle { vm.taskNotifications(false); vm.selectProfile(profile,true); vm.theme("Light"); vm.textSize("Default") }
        waitFor { vm.state.value.connected && !vm.state.value.loading && vm.state.value.profile?.id == profile.id && vm.state.value.sessions.isNotEmpty() }
        ui.runOnIdle { vm.newChat() }
        ui.waitForIdle()
    }
    @After fun cleanup() {
        control("release"); control("release-ack"); control("release-snapshot")
        files.forEach(File::delete)
    }
    private fun centered(label: String) {
        ui.waitForIdle()
        val bounds = ui.onNodeWithTag("Floating composer").fetchSemanticsNode().boundsInWindow
        val width = ui.activity.window.decorView.width.toFloat(); val density = context.resources.displayMetrics.density
        val left = bounds.left/density; val right = (width-bounds.right)/density
        File(output(),"composer-geometry.txt").appendText("$label leftDp=$left rightDp=$right bounds=$bounds\n")
        assertEquals("Left composer margin",14f,left,1f); assertEquals("Right composer margin",14f,right,1f)
        assertEquals("Composer remains centred",left,right,.5f)
        ui.onNodeWithContentDescription("Message input").assertIsDisplayed()
    }
    private fun attachImage(): Attachment {
        val local = File(File(context.cacheDir,"captures").apply { mkdirs() },"p5-shell-${UUID.randomUUID()}.png").also(files::add)
        Bitmap.createBitmap(320,240,Bitmap.Config.ARGB_8888).also { bitmap ->
            bitmap.eraseColor(Color.rgb(30,145,105)); local.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }; bitmap.recycle()
        }
        val uri = FileProvider.getUriForFile(context,"${context.packageName}.camera",local)
        var job: Job? = null
        ui.runOnIdle { assertTrue(vm.beginAttachmentSelection()); job = vm.completeAttachmentSelection(listOf(uri)) }
        waitFor { job!!.isCompleted && !vm.state.value.preparingAttachments }
        return vm.state.value.attachments.single()
    }
    @Test fun centeredComposerAndSidebarPullRefreshPreserveDraftAndActiveConversation() {
        centered("empty-home"); shot("home")
        ui.onNodeWithContentDescription("Message input").performTextInput("P5 multiline\nSecond line\nThird line")
        centered("focused-multiline"); val attachment = attachImage(); centered("attachment")
        ui.onNodeWithContentDescription("Dictate message").performClick()
        ui.onNodeWithText("Dictate with Android").assertIsDisplayed(); shot("dictation-consent")
        device.pressBack(); device.pressBack()
        ui.onNodeWithContentDescription("Open history").performClick()
        ui.onNodeWithText("See all").assertDoesNotExist()
        // The home content remains composed, translated outside the visible drawer.
        ui.onNodeWithContentDescription("Temporary chat").assertIsNotDisplayed()
        val before = metrics()["historyReads"].n()
        ui.onNodeWithContentDescription("Conversation history").performTouchInput { swipeDown() }
        waitFor { !vm.state.value.historyRefreshing && metrics()["historyReads"].n() > before }
        ui.onNodeWithContentDescription("Settings").assertIsDisplayed(); shot("history-refreshed")
        ui.onNodeWithContentDescription("Close history").performClick()
        assertEquals("P5 multiline\nSecond line\nThird line",vm.state.value.draft)
        assertEquals(listOf(attachment),vm.state.value.attachments)
        ui.runOnIdle { vm.removeAttachment(0); vm.selectModel(vm.state.value.discovery.models.single()) }
        control("config",obj("holdPhases" to JsonArray(listOf("start".j()))))
        ui.onNodeWithContentDescription("Send message").performClick()
        waitFor { vm.state.value.current != null && vm.state.value.busy && !vm.state.value.sending }
        val id = vm.state.value.current!!.id
        ui.onNodeWithContentDescription("Message input").performTextInput("P5 next draft during generation")
        centered("generation"); shot("generating")
        ui.onNodeWithContentDescription("Open history").performClick()
        val activeBefore = metrics()["historyReads"].n()
        ui.onNodeWithContentDescription("Conversation history").performTouchInput { swipeDown() }
        waitFor { !vm.state.value.historyRefreshing && metrics()["historyReads"].n() > activeBefore }
        ui.onNodeWithContentDescription("Settings").assertIsDisplayed()
        assertEquals(id,vm.state.value.current?.id); assertTrue(vm.state.value.busy)
        assertEquals("P5 next draft during generation",vm.state.value.draft)
        assertEquals(1L,metrics()["promptRequests"].n())
    }
    @Test fun broadSidebarSwipeWorksOnHomeAndConversationWithoutDiscardingDraft() {
        fun openByBroadSwipe(label: String) {
            ui.onRoot().performTouchInput {
                swipe(Offset(width*.36f,height*.43f),Offset(width*.94f,height*.43f),450)
            }
            ui.onNodeWithContentDescription("Settings").assertIsDisplayed()
            shot("broad-swipe-$label")
            ui.onRoot().performTouchInput {
                swipe(Offset(width*.94f,height*.43f),Offset(width*.30f,height*.43f),450)
            }
            ui.waitForIdle()
            ui.onNodeWithContentDescription("Open history").assertIsDisplayed()
            ui.onNodeWithContentDescription("Settings").assertIsNotDisplayed()
        }
        ui.runOnIdle { vm.draft("P5 broad-swipe home draft") }
        openByBroadSwipe("home")
        assertEquals("P5 broad-swipe home draft",vm.state.value.draft)
        ui.runOnIdle { vm.openSession(vm.state.value.sessions.single { it.id == "ses_fixture_000" }) }
        waitFor { !vm.state.value.loading && vm.state.value.current?.id == "ses_fixture_000" }
        ui.runOnIdle { vm.draft("P5 broad-swipe conversation draft") }
        openByBroadSwipe("conversation")
        assertEquals("ses_fixture_000",vm.state.value.current?.id)
        assertEquals("P5 broad-swipe conversation draft",vm.state.value.draft)
        assertEquals(0L,metrics()["promptRequests"].n())
    }
    @Test fun temporaryDraftSurvivesViewerSettingsRecreationBackgroundAndNetworkLoss() {
        ui.onNodeWithContentDescription("Message input").performTextInput("P5 temporary same draft")
        ui.onNodeWithContentDescription("Temporary chat").performClick()
        ui.onNodeWithText("Start temporary chat").performClick()
        waitFor { vm.state.value.temporary && !vm.state.value.privacyChanging }
        ui.onNodeWithContentDescription("Temporary chat").performClick()
        waitFor { !vm.state.value.temporary && !vm.state.value.privacyChanging }
        assertEquals("P5 temporary same draft",vm.state.value.draft)
        ui.onNodeWithContentDescription("Temporary chat").performClick()
        ui.onNodeWithText("Start temporary chat").performClick()
        waitFor { vm.state.value.temporary && !vm.state.value.privacyChanging }
        val image = attachImage()
        waitFor { ui.onAllNodesWithContentDescription("Loaded image ${image.name}",useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription("Loaded image ${image.name}",useUnmergedTree = true).performTouchInput { click() }
        ui.onNodeWithContentDescription("Close image viewer").assertIsDisplayed(); shot("temporary-viewer")
        ui.onNodeWithContentDescription("Close image viewer").performClick()
        ui.onNodeWithContentDescription("Open history").performClick(); ui.onNodeWithContentDescription("Settings").performClick()
        ui.onNodeWithText("Local profile").assertIsDisplayed(); ui.onNodeWithContentDescription("Close settings").performClick()
        val oldActivity = ui.activity
        instrumentation.runOnMainSync { oldActivity.recreate() }
        waitFor { ui.activity !== oldActivity && ui.activity.lifecycle.currentState == Lifecycle.State.RESUMED }
        assertSame(vm,ViewModelProvider(ui.activity)[ChatViewModel::class.java])
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        control("drop",obj("seconds" to JsonPrimitive(1)))
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        waitFor { vm.state.value.connected }
        assertTrue(vm.state.value.temporary); assertNull(vm.state.value.current)
        assertEquals("P5 temporary same draft",vm.state.value.draft); assertEquals(listOf(image),vm.state.value.attachments)
        centered("temporary-after-lifecycle"); shot("temporary-restored")
        assertEquals(0L,metrics()["promptRequests"].n())
        ui.onNodeWithText("End").performClick(); waitFor { !vm.state.value.temporary && vm.state.value.attachments.isEmpty() }
        waitFor { !File(java.net.URI(image.uri)).exists() }
    }
    @Test fun sentTemporaryIdentitySurvivesIdleAndStopsOnlyOnExplicitFinish() {
        var toggle: Job? = null
        ui.runOnIdle { toggle = vm.setTemporary(true) }; waitFor { toggle!!.isCompleted }
        ui.runOnIdle { vm.selectModel(vm.state.value.discovery.models.single()); vm.draft("P5 owned temporary finish"); vm.send() }
        waitFor { vm.state.value.current != null && !vm.state.value.busy && !vm.state.value.sending }
        val id = vm.state.value.current!!.id; val messages = vm.state.value.messages.map { it.id }
        ui.onNodeWithContentDescription("Temporary chat").assertDoesNotExist()
        ui.runOnIdle { toggle = vm.setTemporary(false) }; waitFor { toggle!!.isCompleted }
        assertTrue(vm.state.value.temporary); assertTrue(vm.state.value.error.orEmpty().contains("fixed after the first send"))
        ui.runOnIdle { vm.dismissError() }
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        var refresh: Job? = null; ui.runOnIdle { refresh = vm.refreshNow() }; waitFor { refresh!!.isCompleted }
        assertEquals(id,vm.state.value.current?.id); assertEquals(messages,vm.state.value.messages.map { it.id })
        assertEquals(id,runBlocking { OpenCodeApi(profile).apply { connect() }.session(id) }.id)
        shot("temporary-sent-idle")
        instrumentation.runOnMainSync { ui.activity.finish() }
        val app = context.applicationContext as LatticeApplication
        val deadline = SystemClock.elapsedRealtime()+15_000
        while(SystemClock.elapsedRealtime() < deadline && runBlocking { app.settings.string("temporary.${LocalCache.scope(profile)}") }.split('|').contains(id)) SystemClock.sleep(50)
        assertFalse(runBlocking { app.settings.string("temporary.${LocalCache.scope(profile)}") }.split('|').contains(id))
        val failure = runBlocking { runCatching { OpenCodeApi(profile).apply { connect() }.session(id) }.exceptionOrNull() }
        assertTrue(failure is ApiFailure && failure.status == 404)
        assertEquals(1L,metrics()["promptRequests"].n())
    }
    @Test fun incomingInlineImagePreservesReaderAnchorAndDecodesAfterReopenAndRecreation() {
        val sid = "ses_fixture_000"
        val rows = (0 until 90).map { n -> obj("id" to "msg_reader_%03d".format(n).j(),
            "type" to "user".j(),"text" to "P5 reader anchor %03d".format(n).j(),
            "time" to obj("created" to JsonPrimitive(1_000L+n))) }
        control("update",obj("sessionID" to sid.j(),"messages" to JsonArray(rows)))
        ui.runOnIdle { vm.openSession(vm.state.value.sessions.single { it.id == sid }) }
        waitFor { !vm.state.value.loading && vm.state.value.messages.size == 90 && metrics()["eventClients"].n() > 0 }
        ui.onNodeWithContentDescription("Conversation messages").performScrollToIndex(20)
        ui.onNodeWithText("P5 reader anchor 020").assertIsDisplayed()
        ui.runOnIdle { vm.draft("P5 reader draft must survive") }
        val anchor = ui.onNodeWithText("P5 reader anchor 020").fetchSemanticsNode().boundsInWindow
        val bytes = ByteArrayOutputStream()
        Bitmap.createBitmap(240,180,Bitmap.Config.ARGB_8888).also { bitmap ->
            bitmap.eraseColor(Color.rgb(45,85,195)); bitmap.compress(Bitmap.CompressFormat.PNG,100,bytes); bitmap.recycle()
        }
        val image = obj("mime" to "image/png".j(),"filename" to "P5-other-client.png".j(),
            "data" to Base64.encodeToString(bytes.toByteArray(),Base64.NO_WRAP).j(),
            "source" to obj("uri" to "file:///another-client/not-on-android.png".j()))
        val message = obj("id" to "msg_reader_image".j(),"type" to "user".j(),"text" to "P5 incoming image".j(),
            "time" to obj("created" to JsonPrimitive(2_000L)),"files" to JsonArray(listOf(image)))
        val event = obj("id" to "evt_shell_other_client".j(),"type" to "session.inbox.delivered".j(),
            "data" to obj("sessionID" to sid.j(),"inboxID" to "msg_reader_image".j()))
        control("update",obj("sessionID" to sid.j(),"message" to message,"events" to JsonArray(listOf(event,event))))
        waitFor { vm.state.value.messages.any { it.id == "msg_reader_image" && it.files.size == 1 } }
        var refresh: Job? = null; ui.runOnIdle { refresh = vm.refreshNow() }; waitFor { refresh!!.isCompleted }
        ui.waitForIdle()
        val after = ui.onNodeWithText("P5 reader anchor 020").fetchSemanticsNode().boundsInWindow
        assertEquals("Incoming image and reconciliation keep reader offset",anchor.top,after.top,1f)
        assertEquals(1,vm.state.value.messages.count { it.id == "msg_reader_image" })
        assertEquals("P5 reader draft must survive",vm.state.value.draft)
        shot("reader-anchor-preserved")
        ui.onNodeWithContentDescription("Conversation messages").performScrollToIndex(90)
        fun loaded() = ui.onAllNodesWithContentDescription("Loaded image P5-other-client.png",useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        waitFor { loaded() }; shot("incoming-image-decoded")
        ui.onNodeWithContentDescription("Loaded image P5-other-client.png",useUnmergedTree = true).performTouchInput { click() }
        ui.onNodeWithContentDescription("Close image viewer").assertIsDisplayed(); shot("incoming-image-fullscreen")
        ui.onNodeWithContentDescription("Close image viewer").performClick()
        val session = vm.state.value.current!!
        ui.runOnIdle { vm.newChat() }; waitFor { vm.state.value.current == null }
        ui.runOnIdle { vm.openSession(session) }; waitFor { !vm.state.value.loading && vm.state.value.messages.size == 91 }
        ui.onNodeWithContentDescription("Conversation messages").performScrollToIndex(90); waitFor { loaded() }
        val oldActivity = ui.activity
        instrumentation.runOnMainSync { oldActivity.recreate() }
        waitFor { ui.activity !== oldActivity && ui.activity.lifecycle.currentState == Lifecycle.State.RESUMED }
        ui.onNodeWithContentDescription("Conversation messages").performScrollToIndex(90); waitFor { loaded() }
        assertEquals("P5 reader draft must survive",vm.state.value.draft)
        assertEquals(0L,metrics()["promptRequests"].n()); shot("incoming-image-after-recreation")
    }
}
