package app.lattice.benchmark

import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs

/** External observer of the installed, optimized release. Never provisions/clears user data.
 * Accessibility polling observes nodes, not physical photon presentation or in-app receipt.
 */
@RunWith(AndroidJUnit4::class)
class Phase3ReleaseInteractionTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    // No instrumentation argument may redirect this observer to the production installation.
    private val target = "app.lattice.benchmarktarget"
    private fun metrics(): JSONObject {
        val connection = URL("http://10.0.2.2:4103/test/metrics").openConnection() as HttpURLConnection
        connection.connectTimeout = 3000; connection.readTimeout = 3000
        return try { JSONObject(connection.inputStream.bufferedReader().use { it.readText() }) } finally { connection.disconnect() }
    }
    private fun await(label: String = "synthetic release interaction",timeout: Long = 15_000,condition: () -> Boolean): Long {
        val end = SystemClock.elapsedRealtime() + timeout
        while(SystemClock.elapsedRealtime() < end) {
            // Compose updates may leave an old accessibility root cached across a tight poll.
            // This is observation overhead, not an app-side optimization.
            if(Build.VERSION.SDK_INT >= 34) instrumentation.uiAutomation.clearCache()
            if(condition()) return SystemClock.elapsedRealtimeNanos()
            SystemClock.sleep(16)
        }
        error("Timed out observing $label")
    }
    private fun launchTarget() {
        Configurator.getInstance().waitForIdleTimeout = 0
        Configurator.getInstance().waitForSelectorTimeout = 0
        instrumentation.context.startActivity(Intent().setComponent(ComponentName(target,"app.lattice.MainActivity"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        await("conversation or already-open history") { device.hasObject(By.desc("Open history")) || device.hasObject(By.desc("Close history")) }
    }
    private fun openSettledHistory() {
        if(!device.hasObject(By.desc("Close history"))) device.findObject(By.desc("Open history")).click()
        // Drawer children exist at their final coordinates while the conversation overlay
        // is still moving and its draggable intentionally intercepts taps. Observe the
        // MOVING overlay, not the static Settings icon, and require its final 78% offset.
        var previousBounds = ""
        var stableSince = SystemClock.elapsedRealtime()
        await("settled unoccluded history settings control") {
            val overlay = device.findObject(By.desc("Close history"))?.visibleBounds
            val settings = device.findObject(By.desc("Settings"))
            val button = settings?.visibleBounds
            val key = overlay?.toShortString().orEmpty()
            val ready = overlay != null && abs(overlay.left - (device.displayWidth * .78f).toInt()) <= 2 &&
                overlay.right == device.displayWidth && settings?.isEnabled == true &&
                button != null && !button.isEmpty && button.right < overlay.left
            if(!ready || key != previousBounds) {
                previousBounds = key; stableSince = SystemClock.elapsedRealtime(); false
            } else SystemClock.elapsedRealtime() - stableSince >= 250
        }
    }
    private fun verifyIsolatedConnection() {
        launchTarget()
        openSettledHistory()
        device.findObject(By.desc("Settings")).click()
        // A fixed seed title falls below the recent-history window as samples accumulate.
        // Verify the selected connection itself instead, without editing it.
        await("selected isolated synthetic profile") { device.hasObject(By.text("Benchmark · synthetic fixture")) }
        device.findObject(By.text("Manage")).click()
        await("synthetic endpoint read-back") { device.hasObject(By.text("http://10.0.2.2:4103")) }
        check(device.findObjects(By.text("http://10.0.2.2:4103")).size == 1)
        device.findObject(By.text("Done")).click()
        await("closed saved connections dialog") { !device.hasObject(By.text("http://10.0.2.2:4103")) }
        device.findObject(By.desc("Close settings")).click()
        await("closed settings") { !device.hasObject(By.desc("Close settings")) }
        await("idle fixture after profile read-back") { metrics().optInt("active") == 0 }
    }
    private fun prepareComposer(fresh: Boolean) {
        // A welcome screen already IS a fresh conversation. Opening history and clicking
        // the first "Chat" node races the sidebar's settle gesture and can hit the
        // translated mode control instead of the drawer button. Never use that fallback.
        if(device.hasObject(By.desc("Close history"))) {
            device.pressBack()
            await("closed history before composer") { !device.hasObject(By.desc("Close history")) }
        }
        if(fresh) device.findObject(By.desc("New conversation"))?.let {
            it.click()
            await("fresh conversation") { !device.hasObject(By.desc("New conversation")) }
        }
        var previousBounds = ""
        var stableSince = SystemClock.elapsedRealtime()
        await("settled visible composer") {
            val field = device.findObject(By.clazz("android.widget.EditText").pkg(target))
            val bounds = field?.visibleBounds
            val key = bounds?.toShortString().orEmpty()
            val visible = field?.isEnabled == true && bounds != null && bounds.width() >= device.displayWidth / 2 &&
                !device.hasObject(By.desc("Close history"))
            if(!visible || key != previousBounds) {
                previousBounds = key; stableSince = SystemClock.elapsedRealtime(); false
            } else SystemClock.elapsedRealtime() - stableSince >= 100
        }
    }
    private fun navigationDoesNotSubmit(initiallyOpen: Boolean) {
        val before = metrics()
        check(listOf("active","pendingAcks","pendingSnapshots").all { before.optInt(it) == 0 })
        launchTarget()
        prepareComposer(fresh = true)
        repeat(2) { iteration ->
            if(initiallyOpen) openSettledHistory()
            check(device.hasObject(By.desc("Close history")) == initiallyOpen)
            println("PHASE3_NAVIGATION initialHistoryOpen=$initiallyOpen iteration=$iteration")
            verifyIsolatedConnection()
            repeat(2) { prepareComposer(fresh = true) }
        }
        val after = metrics()
        check(after.optInt("promptRequests") == before.optInt("promptRequests"))
        check(after.optInt("promptsAccepted") == before.optInt("promptsAccepted"))
        check(after.optInt("active") == 0)
        check(!device.hasObject(By.desc("Close history")))
        check(!device.hasObject(By.desc("New conversation")))
    }
    @Test fun closedHistoryNavigationDoesNotSubmit() = navigationDoesNotSubmit(initiallyOpen = false)
    @Test fun alreadyOpenHistoryNavigationDoesNotSubmit() = navigationDoesNotSubmit(initiallyOpen = true)
    @Test fun repeatedSend() {
        verifyIsolatedConnection()
        val stage = InstrumentationRegistry.getArguments().getString("stage","baseline")
        val run = SystemClock.elapsedRealtime().toString()
        repeat(10) { index ->
            await("idle release controls before sample $index") { !device.hasObject(By.desc("Stop generating")) }
            val fresh = index % 2 == 0
            prepareComposer(fresh)
            val text = "Synthetic Phase3 $stage $run turn $index"
            device.findObject(By.clazz("android.widget.EditText")).text = text
            await("Send message for sample $index") { device.hasObject(By.desc("Send message")) }
            val before = metrics()
            val start = SystemClock.elapsedRealtimeNanos()
            device.findObject(By.desc("Send message")).click()
            val clickReturned = SystemClock.elapsedRealtimeNanos()
            val userAt = await { device.hasObject(By.text(text).clazz("android.widget.TextView")) }
            val textAt = await {
                val userBottom = device.findObject(By.text(text).clazz("android.widget.TextView"))?.visibleBounds?.bottom
                userBottom != null && device.findObjects(By.textStartsWith("This").clazz("android.widget.TextView"))
                    .any { it.visibleBounds.top >= userBottom }
            }
            await { metrics().optInt("active") == 0 }
            val completedAt = SystemClock.elapsedRealtimeNanos()
            // Allow terminal reconciliation, then assert exactly one user node (not a duplicate optimistic row).
            SystemClock.sleep(600)
            await("terminal release controls for sample $index") { !device.hasObject(By.desc("Stop generating")) }
            val count = device.findObjects(By.text(text).clazz("android.widget.TextView")).size
            check(count == 1) { "Expected one visible synthetic user turn, got $count" }
            val after = metrics()
            val row = JSONObject().put("stage",stage).put("sample",index).put("fresh",fresh)
                .put("clickReturnMs",(clickReturned-start)/1e6).put("userNodeMs",(userAt-start)/1e6)
                .put("firstTextNodeMs",(textAt-start)/1e6).put("terminalObservedMs",(completedAt-start)/1e6)
                .put("messageReads",after.optInt("messageReads")-before.optInt("messageReads"))
                .put("activeMessageReads",after.optInt("activeMessageReads")-before.optInt("activeMessageReads"))
            println("PHASE3_SAMPLE $row")
            instrumentation.sendStatus(2,Bundle().apply { putString("phase3_sample",row.toString()) })
        }
    }
}
