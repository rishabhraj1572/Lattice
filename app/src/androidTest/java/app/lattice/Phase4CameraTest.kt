package app.lattice

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import app.lattice.data.*
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/** In-app camera preview and immediate attachment; emulator scene, not genuine optics. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class Phase4CameraTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val device get() = UiDevice.getInstance(instrumentation)
    private val output get() = File(instrumentation.targetContext.getExternalFilesDir(null),"phase4-camera").apply { mkdirs() }
    private lateinit var vm: ChatViewModel
    private val profile = ServerProfile(id = "p4-camera-${UUID.randomUUID()}",name = "Phase4 camera · synthetic",url = "http://10.0.2.2:4103",allowLocalHttp = true)
    private fun waitFor(check: () -> Boolean) = ui.waitUntil(25_000,check)
    private fun evidence(label: String) {
        device.waitForIdle(); device.takeScreenshot(File(output,"$label.png")); device.dumpWindowHierarchy(File(output,"$label.xml"))
    }
    private fun selectCamera() {
        ui.onNodeWithContentDescription("Add attachments or choose model").performClick()
        ui.onNodeWithText("Camera").performTouchInput { click() }
        ui.waitForIdle()
    }
    private fun cameraReady() {
        waitFor { runCatching { ui.onNodeWithText("Capture photo").assertIsEnabled(); true }.getOrDefault(false) }
        ui.onNodeWithText("Take a photo").assertIsDisplayed()
        assertEquals("Camera stays inside Lattice",ui.activity.packageName,device.currentPackageName)
    }
    private fun launchCamera() {
        selectCamera()
        if(androidx.core.content.ContextCompat.checkSelfPermission(ui.activity,android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            val allow = device.wait(Until.findObject(By.res("com.android.permissioncontroller:id/permission_allow_foreground_only_button")),8000)
                ?: device.findObject(By.text("While using the app")) ?: device.findObject(By.text("Only this time"))
                ?: throw AssertionError("Expected the camera permission prompt")
            allow.click()
        }
        cameraReady(); evidence("in-app-camera-open")
    }
    private fun takePhoto() {
        val before = vm.state.value.attachments.size
        ui.onNodeWithText("Capture photo").performClick()
        waitFor { vm.state.value.attachments.size == before + 1 && !vm.state.value.preparingAttachments }
        ui.onNodeWithText("Take a photo").assertDoesNotExist()
        ui.onNodeWithText("Use photo").assertDoesNotExist(); ui.onNodeWithText("Retake").assertDoesNotExist()
        waitFor { File(ui.activity.cacheDir,"captures").listFiles().orEmpty().isEmpty() }
        evidence("immediately-attached-${before+1}")
    }
    @Before fun setup() {
        assertEquals("Camera tests never touch production state","app.lattice.debug",ui.activity.packageName)
        runBlocking { OpenCodeApi(profile).call("/test/reset","POST",obj(),scoped = false) }
        vm = ViewModelProvider(ui.activity)[ChatViewModel::class.java]; waitFor { vm.state.value.ready }
        ui.runOnIdle { vm.selectProfile(profile,true) }
        waitFor { vm.state.value.connected && !vm.state.value.loading }
        ui.runOnIdle { vm.newChat(); vm.draft("P4 camera draft remains editable") }
    }
    @After fun cleanup() {
        evidence("final")
        device.setOrientationNatural(); device.unfreezeRotation()
        runBlocking { OpenCodeApi(profile).call("/test/release","POST",obj(),scoped = false) }
    }
    @Test fun aPermissionDenialReleasesSelectionAndGrantStartsPreview() {
        assertNotEquals("Revoke debug CAMERA permission before this ordered test",android.content.pm.PackageManager.PERMISSION_GRANTED,
            androidx.core.content.ContextCompat.checkSelfPermission(ui.activity,android.Manifest.permission.CAMERA))
        selectCamera()
        val deny = device.wait(Until.findObject(By.res("com.android.permissioncontroller:id/permission_deny_button")),8000)
            ?: throw AssertionError("Expected the camera permission prompt")
        deny.click()
        waitFor { vm.state.value.error?.contains("Camera access was not granted") == true }
        assertTrue(vm.state.value.attachments.isEmpty())
        ui.runOnIdle { vm.dismissError() }
        launchCamera(); ui.onNodeWithContentDescription("Close camera").performClick()
        ui.onNodeWithText("Take a photo").assertDoesNotExist()
        ui.runOnIdle { assertTrue(vm.beginAttachmentSelection()); vm.completeAttachmentSelection(emptyList()) }
        assertEquals("P4 camera draft remains editable",vm.state.value.draft)
    }
    @Test fun bCaptureAttachesImmediatelyAcrossRecreationRotationAndCancellation() {
        launchCamera()
        ui.activityRule.scenario.recreate(); cameraReady()
        assertSame(vm,ViewModelProvider(ui.activity)[ChatViewModel::class.java])
        device.setOrientationLeft(); cameraReady(); takePhoto()
        device.setOrientationNatural()
        launchCamera(); takePhoto()
        assertTrue(vm.state.value.attachments.all { it.mime.startsWith("image/") && it.size > 0 })
        for(attachment in vm.state.value.attachments) {
            val bitmap = android.graphics.BitmapFactory.decodeFile(java.net.URI(attachment.uri).path)
            assertNotNull("Attached photo is a decodable JPEG",bitmap)
            assertTrue(bitmap.width > 0 && bitmap.height > 0); bitmap.recycle()
        }
        launchCamera(); device.pressBack(); ui.onNodeWithText("Take a photo").assertDoesNotExist()
        assertEquals(2,vm.state.value.attachments.size); assertEquals("P4 camera draft remains editable",vm.state.value.draft)
        val metrics = runBlocking { OpenCodeApi(profile).call("/test/metrics",scoped = false).o() }
        assertEquals(0L,metrics["promptRequests"].n())
        evidence("two-immediate-attachments")
        File(output,"result.txt").writeText("In-app emulator camera: activity recreation, rotation, two single-press captures, immediate attachment, JPEG decoding, capture-file cleanup and cancel.\nattachments=2\nrequests=0\nGenuine optics and process-death restoration not measured.\n")
    }
    @Test fun cChangingDraftClosesCameraAndRejectsStaleResult() {
        launchCamera()
        val owner = vm.cameraOwnerKey()
        val target = vm.state.value.sessions.first()
        ui.runOnIdle { vm.openSession(target) }
        waitFor { !vm.state.value.loading && vm.state.value.current?.id == target.id }
        ui.onNodeWithText("Take a photo").assertDoesNotExist()
        ui.runOnIdle {
            assertNull(vm.confirmCameraAttachment(android.net.Uri.parse("content://app.lattice.debug.camera/captures/stale.jpg"),owner,false))
        }
        assertTrue(vm.state.value.attachments.isEmpty())
        assertTrue(vm.state.value.error?.contains("no longer belongs") == true)
        ui.runOnIdle { vm.dismissError(); assertTrue(vm.beginAttachmentSelection()); vm.completeAttachmentSelection(emptyList()) }
    }
}
