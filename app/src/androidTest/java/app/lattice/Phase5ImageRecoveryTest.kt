package app.lattice

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Process
import android.util.Base64
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import app.lattice.data.*
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Opt-in, two invocations separated by host force-stop of app.lattice.debug.
 * All IDs, pixels and persisted markers are synthetic; no production UID access. */
@RunWith(AndroidJUnit4::class)
class Phase5ImageRecoveryTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val app get() = context.applicationContext as LatticeApplication
    private val marker get() = context.getSharedPreferences("phase5-image-recovery",0)
    private val profile = ServerProfile(id = "phase5-image-recovery",name = "P5 restart · synthetic",url = "http://10.0.2.2:4103",allowLocalHttp = true)
    private val sid = "ses_fixture_000"
    private val draft = "P5 image restart keeps this unsent draft"
    private val remoteName = "P5-restart-inline.png"
    private lateinit var vm: ChatViewModel
    private fun call(path: String,value: JsonObject = obj()) = runBlocking { OpenCodeApi(profile).call(path,"POST",value,scoped = false) }
    private fun waitFor(check: () -> Boolean) = ui.waitUntil(25_000,check)
    private fun loaded(name: String) = ui.onAllNodesWithContentDescription("Loaded image $name",useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun metrics() = runBlocking { OpenCodeApi(profile).call("/test/metrics",scoped = false).o() }
    private fun evidence(stage: String) {
        val out = File(context.getExternalFilesDir(null),"phase5-image-recovery").apply { mkdirs() }
        File(out,"$stage.json").writeText(obj("stage" to stage.j(),"pid" to JsonPrimitive(Process.myPid()),
            "preparedPid" to JsonPrimitive(marker.getInt("pid",0)),"draftPreserved" to JsonPrimitive(vm.state.value.draft == draft),
            "preparedImageCount" to JsonPrimitive(vm.state.value.attachments.size),
            "sentInlineImageDecoded" to JsonPrimitive(loaded(remoteName)),
            "preparedLocalImageDecoded" to JsonPrimitive(loaded(vm.state.value.attachments.single().name)),
            "promptRequests" to JsonPrimitive(metrics()["promptRequests"].n()),"productionDataAccessed" to JsonPrimitive(false)).toString())
        ui.waitForIdle()
        assertTrue(UiDevice.getInstance(instrumentation).takeScreenshot(File(out,"$stage.png")))
    }
    @Before fun setup() {
        assertEquals("app.lattice.debug",context.packageName)
        Assume.assumeTrue("Two-stage host orchestration is required",InstrumentationRegistry.getArguments().getString("phase5Recovery") == "true")
        vm = ViewModelProvider(ui.activity)[ChatViewModel::class.java]
        waitFor { vm.state.value.ready }
    }
    @Test fun prepareImagesAndDraft() {
        call("/test/reset")
        ui.runOnIdle { vm.taskNotifications(false); vm.cacheEnabled(true); vm.selectProfile(profile,true); vm.theme("Light"); vm.textSize("Default") }
        waitFor { vm.state.value.connected && !vm.state.value.loading && vm.state.value.profile?.id == profile.id }
        val bytes = ByteArrayOutputStream().use { out ->
            Bitmap.createBitmap(240,180,Bitmap.Config.ARGB_8888).also { bitmap ->
                bitmap.eraseColor(Color.rgb(50,110,190)); bitmap.compress(Bitmap.CompressFormat.PNG,100,out); bitmap.recycle()
            }; out.toByteArray()
        }
        val image = obj("mime" to "image/png".j(),"filename" to remoteName.j(),"data" to Base64.encodeToString(bytes,Base64.NO_WRAP).j(),
            "source" to obj("uri" to "file:///another-client/not-on-android.png".j()))
        val message = obj("id" to "msg_p5_restart_image".j(),"type" to "user".j(),"text" to "P5 persisted synthetic image".j(),
            "time" to obj("created" to JsonPrimitive(1000L)),"files" to JsonArray(listOf(image)))
        call("/test/update",obj("sessionID" to sid.j(),"messages" to JsonArray(listOf(message))))
        ui.runOnIdle { vm.openSession(vm.state.value.sessions.single { it.id == sid }) }
        waitFor { !vm.state.value.loading && loaded(remoteName) }
        val raw = File(File(context.cacheDir,"captures").apply { mkdirs() },"P5-restart-local.png").apply { writeBytes(bytes) }
        val uri = FileProvider.getUriForFile(context,"${context.packageName}.camera",raw)
        var job: Job? = null
        ui.runOnIdle { assertTrue(vm.beginAttachmentSelection()); job = vm.completeAttachmentSelection(listOf(uri)) }
        waitFor { job!!.isCompleted && !vm.state.value.preparingAttachments && vm.state.value.attachments.size == 1 }
        raw.delete()
        val local = vm.state.value.attachments.single()
        waitFor { loaded(local.name) }
        ui.runOnIdle { vm.draft(draft) }
        val scope = LocalCache.scope(profile)
        waitFor { runBlocking { app.settings.string("draft.$scope.$sid") == draft && app.settings.string("session.$scope") == sid &&
            app.cache.messages(scope,sid).any { it.id == "msg_p5_restart_image" && it.files.size == 1 } &&
            AttachmentStore(context).load("$scope.$sid") == listOf(local) } }
        assertTrue(marker.edit().putInt("pid",Process.myPid()).putString("localName",local.name).commit())
        assertEquals(0L,metrics()["promptRequests"].n())
        evidence("prepared")
    }
    @Test fun verifyImagesAfterForceStop() {
        val before = marker.getInt("pid",0)
        assertTrue("Run prepareImagesAndDraft first",before > 0)
        assertNotEquals("A real process boundary is required",before,Process.myPid())
        waitFor { vm.state.value.connected && !vm.state.value.loading && !vm.state.value.historyLoading && vm.state.value.profile?.id == profile.id }
        assertNull(vm.state.value.current); assertTrue(vm.state.value.messages.isEmpty())
        assertTrue(vm.state.value.attachments.isEmpty()); assertNotEquals(draft,vm.state.value.draft)
        assertTrue(UiDevice.getInstance(instrumentation).takeScreenshot(File(context.getExternalFilesDir(null),"phase5-image-recovery/cold-new-chat.png")))
        ui.runOnIdle { vm.openSession(vm.state.value.sessions.single { it.id == sid }) }
        waitFor { !vm.state.value.loading && vm.state.value.attachments.size == 1 && loaded(remoteName) }
        assertEquals(draft,vm.state.value.draft)
        assertEquals(marker.getString("localName",null),vm.state.value.attachments.single().name)
        waitFor { loaded(vm.state.value.attachments.single().name) }
        assertEquals(0L,metrics()["promptRequests"].n())
        evidence("restored")
        // Only this test's prepared draft file is removed, after recording proof.
        ui.runOnIdle { vm.removeAttachment(0); vm.draft("") }
        assertTrue(marker.edit().clear().commit())
    }
}
