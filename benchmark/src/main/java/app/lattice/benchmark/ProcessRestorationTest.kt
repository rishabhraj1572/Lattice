package app.lattice.benchmark

import android.content.ComponentName
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import java.net.HttpURLConnection
import java.net.URL
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** This instrumentation runs in a DIFFERENT package, so the target can really die. */
@RunWith(AndroidJUnit4::class)
class ProcessRestorationTest {
    private val target = "app.lattice.benchmarktarget"
    private fun fixture(offline: Boolean) {
        val connection = URL("http://10.0.2.2:4103/test/offline").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"; connection.doOutput = true
            connection.setRequestProperty("Content-Type","application/json")
            connection.outputStream.use { it.write("{\"offline\":$offline}".toByteArray()) }
            assertEquals(200,connection.responseCode)
        } finally { connection.disconnect() }
    }
    @Test fun cachedConversationAndDraftSurviveActualProcessDeathOffline() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val device = UiDevice.getInstance(instrumentation)
        fun launch(activity: String) = instrumentation.context.startActivity(Intent()
            .setComponent(ComponentName(target,"app.lattice.$activity"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        fun captureFailure(name: String) {
            val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
            if(!output.isNullOrBlank()) {
                val directory = java.io.File(output).apply { mkdirs() }
                device.takeScreenshot(java.io.File(directory,"$name.png"))
                device.dumpWindowHierarchy(java.io.File(directory,"$name.xml"))
            }
        }
        launch("BenchmarkSetupActivity")
        check(device.wait(Until.hasObject(By.desc("Open history")),20_000))
        device.findObject(By.desc("Open history")).click()
        check(device.wait(Until.hasObject(By.text("Designing a calmer workspace")),20_000))
        device.findObject(By.text("Designing a calmer workspace")).click()
        check(device.wait(Until.hasObject(By.textContains("A little less noise")),20_000))
        val draft = "Draft survives a real process restart"
        // Compose exposes the content-description wrapper separately from EditText.
        // SET_TEXT on the wrapper can silently do nothing, invalidating this test.
        check(device.wait(Until.hasObject(By.clazz("android.widget.EditText")),5_000))
        val editors = device.findObjects(By.clazz("android.widget.EditText"))
        assertEquals("Only the composer should be editable",1,editors.size)
        editors.single().click()
        editors.single().text = draft
        check(device.wait(Until.hasObject(By.text(draft)),5_000)) {
            captureFailure("restoration-entry-failure")
            "The draft was not entered before process death"
        }
        device.pressBack(); Thread.sleep(1200) // Allow the explicitly debounced disk write.
        val oldPid = device.executeShellCommand("pidof $target").trim()
        assertTrue(oldPid.isNotBlank())
        fixture(true)
        try {
            device.executeShellCommand("am force-stop $target")
            assertTrue(device.executeShellCommand("pidof $target").isBlank())
            launch("MainActivity")
            check(device.wait(Until.hasObject(By.text(draft)),20_000)) {
                captureFailure("restoration-failure")
                "Draft was not restored"
            }
            check(device.wait(Until.hasObject(By.textContains("A little less noise")),20_000)) { "Room conversation was not restored" }
            check(device.wait(Until.hasObject(By.text("Offline · cached history")),20_000))
            val newPid = device.executeShellCommand("pidof $target").trim()
            assertTrue(newPid.isNotBlank()); assertNotEquals(oldPid,newPid)
            println("Restoration verified with distinct target PIDs; cached content and draft visible offline.")
        } finally { fixture(false) }
    }
}
