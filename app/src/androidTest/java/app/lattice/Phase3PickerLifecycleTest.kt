package app.lattice

import android.os.SystemClock
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiSelector
import androidx.test.uiautomator.Until
import app.lattice.data.*
import java.io.File
import java.net.URI
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TestName
import org.junit.runner.RunWith

/** Actual ACTION_OPEN_DOCUMENT UI and activity results; no user files, only a fixed test-provider root. */
@RunWith(AndroidJUnit4::class)
class Phase3PickerLifecycleTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    @get:Rule val name = TestName()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val device get() = UiDevice.getInstance(instrumentation)
    private lateinit var vm: ChatViewModel
    private val profile = ServerProfile(id = "picker-ui-${java.util.UUID.randomUUID()}",name = "Picker lifecycle · synthetic",
        url = "http://10.0.2.2:4103",allowLocalHttp = true)
    private fun waitFor(check: () -> Boolean) = ui.waitUntil(20_000,check)
    private fun output() = File(InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        ?: File(instrumentation.targetContext.getExternalFilesDir(null),"phase3-picker").path).apply { mkdirs() }
    private fun capture(suffix: String) {
        if(device.currentPackageName == instrumentation.targetContext.packageName) ui.waitForIdle()
        SystemClock.sleep(350) // Unmeasured evidence settling, never a latency sample.
        assertTrue(device.takeScreenshot(File(output(),"${name.methodName}-$suffix.png")))
        device.dumpWindowHierarchy(File(output(),"${name.methodName}-$suffix.xml"))
    }
    @Before fun setup() {
        runBlocking { OpenCodeApi(profile).call("/test/reset","POST",scoped = false) }
        vm = ViewModelProvider(ui.activity)[ChatViewModel::class.java]
        waitFor { vm.state.value.ready }
        ui.runOnIdle { vm.taskNotifications(false); vm.selectProfile(profile,true); vm.theme("Light"); vm.newChat() }
        waitFor { vm.state.value.connected && !vm.state.value.loading && vm.state.value.profile?.id == profile.id }
        ui.onNodeWithContentDescription("Message input").performTextInput("Keep picker draft")
    }
    @After fun cleanup() {
        try {
            capture("cleanup")
            if(device.currentPackageName?.contains("documentsui") == true) device.pressBack()
            runBlocking { OpenCodeApi(profile).call("/test/release","POST",scoped = false) }
        } finally {
            File(output(),"${name.methodName}-summary.txt").writeText("Actual system picker; fixed synthetic documents only.\n" +
                "profile=${vm.state.value.profile?.id}\ndraft=${vm.state.value.draft}\n" +
                "attachments=${vm.state.value.attachments.map { it.name }}\nerror=${vm.state.value.error}\n")
        }
    }
    private fun launchPicker() {
        ui.onNodeWithContentDescription("Add attachments or choose model").performClick()
        ui.onNodeWithText("Files").performClick()
        assertTrue("Actual system picker must open",device.wait(Until.hasObject(By.pkg("com.google.android.documentsui")),8_000))
    }
    private fun assertNoAutomaticSend() {
        val metrics = runBlocking { OpenCodeApi(profile).call("/test/metrics",scoped = false).o() }
        assertTrue("Picker results must never submit a prompt",metrics["phases"].a().isEmpty())
        File(output(),"${name.methodName}-no-send.txt").writeText("syntheticPromptRuns=${metrics["phases"].a().size}\n")
    }
    private fun chooseFirstDocument() {
        if(device.findObject(By.text("phase3-first.txt")) == null) {
            val root = device.findObject(UiSelector().packageName("com.google.android.documentsui").text("Phase3 synthetic files"))
            if(!root.exists()) {
                val roots = device.findObject(By.desc("Show roots")) ?: device.findObject(By.desc("Navigate up"))
                    ?: throw AssertionError("System picker has no observed roots control")
                roots.click()
            }
            assertTrue("Fixed synthetic root is listed",root.waitForExists(5_000))
            device.waitForIdle()
            // UiSelector resolves at click time: DocumentsUI refreshes its root nodes asynchronously.
            assertTrue("Fixed synthetic root is selected",root.click())
        }
        val doc = device.findObject(UiSelector().packageName("com.google.android.documentsui").text("phase3-first.txt"))
        assertTrue("Fixed synthetic document is listed",doc.waitForExists(5_000))
        capture("fixed-root")
        assertTrue("Fixed synthetic document is selected",doc.click())
        assertTrue(device.wait(Until.gone(By.pkg("com.google.android.documentsui")),8_000))
        waitFor { ui.activity.lifecycle.currentState == Lifecycle.State.RESUMED }
        ui.waitForIdle()
    }
    @Test fun cancelReopenSelectAndRemoveUsesActualPickerResultWithoutSending() {
        launchPicker(); capture("open"); device.pressBack()
        waitFor { ui.activity.lifecycle.currentState == Lifecycle.State.RESUMED }; ui.waitForIdle()
        assertTrue(vm.state.value.attachments.isEmpty()); assertEquals("Keep picker draft",vm.state.value.draft)
        launchPicker(); chooseFirstDocument()
        waitFor { vm.state.value.attachments.size == 1 }
        val file = vm.state.value.attachments.single()
        assertEquals("phase3-first.txt",file.name); assertEquals("text/plain",file.mime)
        assertEquals("Synthetic attachment A",File(URI(file.uri)).readText())
        ui.onNodeWithText("phase3-first.txt").assertIsDisplayed(); capture("attached")
        ui.onNodeWithContentDescription("Remove phase3-first.txt").performClick()
        waitFor { vm.state.value.attachments.isEmpty() }
        ui.onNodeWithText("phase3-first.txt").assertDoesNotExist()
        ui.onNodeWithContentDescription("Message input").assertTextEquals("Keep picker draft")
        capture("removed"); assertNoAutomaticSend()
        assertEquals("Keep picker draft",vm.state.value.draft); assertNull(vm.state.value.current); assertNull(vm.state.value.error)
    }
    @Test fun recreationWhilePickerIsOpenRetainsOnlyItsOriginalDraftOwner() {
        launchPicker(); val oldActivity = ui.activity
        instrumentation.runOnMainSync { oldActivity.recreate() }
        chooseFirstDocument()
        waitFor { vm.state.value.attachments.size == 1 }
        assertNotSame(oldActivity,ui.activity)
        assertSame(vm,ViewModelProvider(ui.activity)[ChatViewModel::class.java])
        assertEquals("Keep picker draft",vm.state.value.draft)
        ui.onNodeWithText("phase3-first.txt").assertIsDisplayed(); capture("recreated-attached")
        assertNoAutomaticSend()
        assertNull(vm.state.value.current); assertNull(vm.state.value.error)
    }
    @Test fun profileChangeWhilePickerIsOpenRejectsLateActualActivityResult() {
        launchPicker()
        val other = profile.copy(id = profile.id + "-other",name = "Other picker owner · synthetic")
        instrumentation.runOnMainSync { vm.selectProfile(other,true) }
        waitFor { vm.state.value.profile?.id == other.id && vm.state.value.connected && !vm.state.value.loading }
        instrumentation.runOnMainSync { vm.draft("New profile draft") }
        chooseFirstDocument(); ui.waitForIdle()
        assertEquals(other.id,vm.state.value.profile?.id)
        assertEquals("New profile draft",vm.state.value.draft); assertTrue(vm.state.value.attachments.isEmpty())
        ui.onNodeWithContentDescription("Message input").assertTextEquals("New profile draft")
        ui.onNodeWithText("phase3-first.txt").assertDoesNotExist(); assertNoAutomaticSend()
        assertNull(vm.state.value.current); assertNull(vm.state.value.error); capture("late-result-rejected")
    }
}
