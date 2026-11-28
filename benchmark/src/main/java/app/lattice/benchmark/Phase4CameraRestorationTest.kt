package app.lattice.benchmark

import android.content.ComponentName
import android.content.Intent
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.regex.Pattern
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** External observer: only the isolated benchmark target dies, never the production UID. */
@RunWith(AndroidJUnit4::class)
class Phase4CameraRestorationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val target = "app.lattice.benchmarktarget"
    private val output get() = File(instrumentation.context.getExternalFilesDir(null),"phase4-camera-process").apply { mkdirs() }
    private fun capture(label: String) { device.waitForIdle(); device.takeScreenshot(File(output,"$label.png")); device.dumpWindowHierarchy(File(output,"$label.xml")) }
    private fun fixture(path: String,body: String? = null,method: String = "POST"): JSONObject {
        val c = URL("http://10.0.2.2:4103$path").openConnection() as HttpURLConnection
        c.connectTimeout = 5_000; c.readTimeout = 5_000
        return try {
            if(body != null) { c.requestMethod = method; c.doOutput = true; c.setRequestProperty("Content-Type","application/json"); c.outputStream.use { it.write(body.toByteArray()) } }
            assertTrue(c.responseCode in 200..299); c.inputStream.bufferedReader().use { it.readText() }.let { if(it.isBlank()) JSONObject() else JSONObject(it) }
        } finally { c.disconnect() }
    }
    private fun waitFor(label: String,timeout: Long = 15_000,check: () -> Boolean) {
        val until = SystemClock.elapsedRealtime()+timeout
        while(SystemClock.elapsedRealtime() < until) { instrumentation.uiAutomation.clearCache(); if(check()) return; SystemClock.sleep(100) }
        capture("failure-$label"); error("Timed out: $label")
    }
    private fun clickDescription(label: String) {
        val node = device.wait(Until.findObject(By.desc(label)),10_000) ?: error("Missing $label")
        node.click()
    }
    private fun openCamera() {
        clickDescription("Add attachments or choose model")
        device.wait(Until.findObject(By.text("Camera")),5_000)?.click() ?: error("Camera menu absent")
    }
    @Test fun denialAndRealBackgroundProcessDeathReturnToMatchingDraftWithoutSubmitting() {
        instrumentation.context.startActivity(Intent().setComponent(ComponentName(target,"app.lattice.BenchmarkSetupActivity"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        // Resetting this isolated fixture can invalidate its previously selected session.
        waitFor("fixture-ready") {
            device.findObject(By.text("Got it"))?.click()
            device.hasObject(By.desc("Open history"))
        }
        // Setup resets the fixture; absent counters mean zero, and only deltas matter.
        val promptsBefore = fixture("/test/metrics").optInt("promptRequests",0)
        // A dedicated fixture session avoids replacing the retained new-chat draft.
        val session = fixture("/api/session","{}").getJSONObject("data")
        fixture("/api/session/${session.getString("id")}","{\"title\":\"Lattice Phase 4 camera process\"}","PATCH")
        clickDescription("Open history")
        val title = device.wait(Until.findObject(By.text("Lattice Phase 4 camera process")),10_000) ?: error("Dedicated fixture session absent: ${session.optString("id")}")
        title.click()
        val draft = "P4 dedicated camera process draft"
        device.wait(Until.findObject(By.clazz("android.widget.EditText").pkg(target)),10_000)!!.apply { click(); text = draft }
        waitFor("draft-readback") { device.hasObject(By.text(draft)) }; capture("01-focused-keyboard-owner")
        device.pressBack(); SystemClock.sleep(1200)
        // Permission changes are confined to this synthetic benchmark package.
        device.executeShellCommand("pm revoke $target android.permission.CAMERA")
        device.executeShellCommand("pm clear-permission-flags $target android.permission.CAMERA user-set user-fixed")
        device.waitForIdle(); SystemClock.sleep(500)
        device.executeShellCommand("am start -W -n $target/app.lattice.MainActivity")
        waitFor("draft-after-revoke") { device.hasObject(By.text(draft)) }
        openCamera()
        val deny = device.wait(Until.findObject(By.res(Pattern.compile(".*:id/permission_deny_button"))),8_000)
            ?: run { capture("failure-camera-permission"); error("Actual camera permission prompt absent") }
        capture("02-camera-permission"); deny.click()
        waitFor("denial-error") { device.hasObject(By.textContains("Camera access was not granted")) }
        assertTrue(device.hasObject(By.text(draft))); capture("03-denied-draft-preserved")
        clickDescription("Dismiss error")
        // Grant the isolated app's camera permission, then exercise a real saved result.
        device.executeShellCommand("pm grant $target android.permission.CAMERA")
        openCamera(); waitFor("camera-open") { device.currentPackageName == "com.android.camera2" }; capture("04-camera-before-death")
        SystemClock.sleep(1500) // Activity's saved-state handoff completes while Camera2 is foreground.
        val before = device.executeShellCommand("pidof $target").trim(); assertTrue(before.isNotBlank())
        device.executeShellCommand("am kill $target")
        waitFor("target-dead") { device.executeShellCommand("pidof $target").isBlank() }
        assertEquals("com.android.camera2",device.currentPackageName)
        val shutter = device.wait(Until.findObject(By.desc(Pattern.compile("(?i).*(shutter|take photo|capture photo).*"))),8_000) ?: error("No Camera2 shutter")
        shutter.click()
        device.wait(Until.findObject(By.desc(Pattern.compile("(?i)(done|confirm|save|use photo)"))),8_000)?.click()
        waitFor("restored-preview",25_000) { device.hasObject(By.text("Use photo")) }
        val after = device.executeShellCommand("pidof $target").trim(); assertTrue(after.isNotBlank()); assertNotEquals(before,after)
        capture("05-restored-capture-preview")
        device.findObject(By.text("Use photo")).click()
        waitFor("restored-prepared-photo",25_000) { device.hasObject(By.descStartsWith("Remove photo-")) || device.findObjects(By.descStartsWith("Remove ")).isNotEmpty() }
        assertTrue(device.hasObject(By.text(draft)))
        assertEquals(promptsBefore,fixture("/test/metrics").optInt("promptRequests",0))
        capture("06-restored-prepared-draft")
        File(output,"result.json").writeText(JSONObject().put("target",target).put("pidBefore",before).put("pidAfter",after)
            .put("actualProcessDeath",true).put("cameraApp","com.android.camera2").put("permissionDenialPreservedDraft",true)
            .put("matchingDraftRestored",true).put("preparedAttachments",1).put("promptRequests",0).toString(2))
    }
}
