package app.lattice

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import app.lattice.data.*
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Actual image-filtered DocumentsUI; exposes only the fixed synthetic test-provider image. */
@RunWith(AndroidJUnit4::class)
class Phase4PhotosPickerTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val device get() = UiDevice.getInstance(instrumentation)
    private val profile = ServerProfile(id = "p4-photos-${java.util.UUID.randomUUID()}",name = "P4 photos · synthetic",url = "http://10.0.2.2:4103",allowLocalHttp = true)
    private lateinit var vm: ChatViewModel
    private fun imageItem() = device.findObject(By.pkg("com.google.android.documentsui").text("phase4-synthetic.png"))
        ?: device.findObject(By.pkg("com.google.android.documentsui").descStartsWith("phase4-synthetic.png,"))
    private fun waitFor(check: () -> Boolean) = ui.waitUntil(20_000,check)
    private fun evidence(label: String) {
        val dir = File(instrumentation.targetContext.getExternalFilesDir(null),"phase4-photos").apply { mkdirs() }
        device.waitForIdle(); device.takeScreenshot(File(dir,"$label.png")); device.dumpWindowHierarchy(File(dir,"$label.xml"))
    }
    @Before fun setup() {
        assertEquals("app.lattice.debug",ui.activity.packageName)
        runBlocking { OpenCodeApi(profile).call("/test/reset","POST",scoped = false) }
        vm = ViewModelProvider(ui.activity)[ChatViewModel::class.java]; waitFor { vm.state.value.ready }
        ui.runOnIdle { vm.selectProfile(profile,true) }; waitFor { vm.state.value.connected && !vm.state.value.loading }
        ui.runOnIdle { vm.newChat(); vm.draft("P4 photos draft") }
    }
    @After fun cleanup() { evidence("final"); runBlocking { OpenCodeApi(profile).call("/test/release","POST",scoped = false) } }
    private fun launch() {
        ui.onNodeWithContentDescription("Add attachments or choose model").performClick()
        ui.onNodeWithText("Photos").performTouchInput { click() }
        assertTrue(device.wait(Until.hasObject(By.pkg("com.google.android.documentsui")),8_000))
    }
    @Test fun actualPhotoSelectionCancelPreviewRemoveAndActivityRestorationPreserveDraft() {
        launch(); evidence("image-picker-open"); device.pressBack()
        waitFor { device.currentPackageName == "app.lattice.debug" }
        assertTrue(vm.state.value.attachments.isEmpty()); assertEquals("P4 photos draft",vm.state.value.draft)
        launch()
        if(imageItem() == null) {
            (device.findObject(By.desc("Show roots")) ?: device.findObject(By.desc("Navigate up")))?.click()
            assertTrue("Fixed synthetic root absent",device.wait(Until.hasObject(By.pkg("com.google.android.documentsui").text("Phase3 synthetic files")),5_000))
            device.waitForIdle(); evidence("synthetic-root-drawer")
            // Hierarchy/screenshot capture can invalidate UiObject2. Resolve after evidence.
            // Recent also has an identically named provider shortcut behind the drawer.
            // Resolve only inside the visible roots drawer, never that obscured shortcut.
            var row = device.findObject(By.res("com.google.android.documentsui:id/drawer_roots"))
                ?.findObject(By.text("Phase3 synthetic files"))
                ?: error("Fixed synthetic root disappeared")
            while(!row.isClickable && row.parent != null) row = row.parent
            row.click(); evidence("synthetic-root-clicked")
            assertTrue("Fixed synthetic root must actually become current",
                device.wait(Until.hasObject(By.text("Phase3 synthetic files").res("com.google.android.documentsui:id/breadcrumb_text")),5_000))
        }
        assertTrue("Fixed image absent from the image-filtered provider",device.wait(Until.hasObject(
            By.pkg("com.google.android.documentsui").descStartsWith("phase4-synthetic.png,")),5_000) || imageItem() != null)
        evidence("synthetic-image-only")
        // Grid mode exposes a filename in the tile description, not a text node. Resolve
        // after evidence and click the tile centre (not its separate preview affordance).
        (imageItem() ?: error("Fixed image disappeared after evidence")).click()
        waitFor { vm.state.value.attachments.size == 1 && !vm.state.value.preparingAttachments }
        val prepared = vm.state.value.attachments.single(); assertTrue(prepared.mime.startsWith("image/")); assertTrue(prepared.size > 0)
        evidence("prepared-thumbnail")
        instrumentation.runOnMainSync { ui.activity.recreate() }
        ui.onNodeWithContentDescription(prepared.name).assertIsDisplayed().performClick()
        ui.onNodeWithContentDescription("Close image viewer").assertIsDisplayed(); evidence("fullscreen-preview")
        ui.onNodeWithContentDescription("Close image viewer").performClick()
        ui.onNodeWithContentDescription("Remove ${prepared.name}").performClick()
        waitFor { vm.state.value.attachments.isEmpty() }
        assertEquals("P4 photos draft",vm.state.value.draft)
        assertEquals(0L,runBlocking { OpenCodeApi(profile).call("/test/metrics",scoped = false).o()["promptRequests"].n() })
    }
}
