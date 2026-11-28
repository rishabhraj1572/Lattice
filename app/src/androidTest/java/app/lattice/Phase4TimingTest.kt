package app.lattice

import android.os.Process
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import app.lattice.data.*
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Repeated synthetic UI lifecycle observations; no physical-presentation or real-network claim. */
@RunWith(AndroidJUnit4::class)
class Phase4TimingTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val device get() = UiDevice.getInstance(instrumentation)
    private lateinit var vm: ChatViewModel
    private var diagnosticsBefore = "false"
    private val settings get() = (ui.activity.application as LatticeApplication).settings
    private val profile = ServerProfile(id = "p4-timing-${java.util.UUID.randomUUID()}",name = "P4 timing · synthetic",
        url = "http://10.0.2.2:4103",allowLocalHttp = true)
    private val api get() = OpenCodeApi(profile)
    private fun waitFor(check: () -> Boolean) = ui.waitUntil(30_000,check)
    private fun rows(): List<JsonObject> = device.executeShellCommand("logcat -d -v raw --pid=${Process.myPid()} -s LatticeTiming:I '*:S'")
        .lineSequence().mapNotNull { runCatching { wireJson.parseToJsonElement(it).jsonObject }.getOrNull() }.toList()
    @Before fun setup() {
        assertEquals("app.lattice.debug",ui.activity.packageName)
        runBlocking { api.call("/test/reset","POST",scoped = false); diagnosticsBefore = settings.string("diagnostics","false") }
        vm = ViewModelProvider(ui.activity)[ChatViewModel::class.java]
        waitFor { vm.state.value.ready }
        ui.runOnIdle { vm.selectProfile(profile,true) }
        waitFor { vm.state.value.connected && !vm.state.value.loading }
        ui.runOnIdle { vm.diagnostics(true) }
    }
    @After fun cleanup() {
        if(::vm.isInitialized) ui.runOnIdle { vm.diagnostics(diagnosticsBefore == "true") }
        runBlocking { api.call("/test/release","POST",scoped = false) }
    }
    @Test fun fiveVisibleSendsRecordLifecycleAndCoalescedReceiveToDrawWithoutContent() {
        val all = mutableListOf<JsonElement>()
        val output = File(instrumentation.targetContext.getExternalFilesDir(null),"phase4-ui-timing").apply { mkdirs() }
        for(scenario in listOf("normal","normal","activity","activity","high-rate")) {
            runBlocking { api.call("/test/config","POST",obj("scenario" to scenario.j()),scoped = false) }
            ui.runOnIdle { vm.newChat(); vm.selectModel(vm.state.value.discovery.models.single()); vm.draft("Synthetic timing probe") }
            val before = rows().size
            ui.onNodeWithContentDescription("Send message").performClick()
            waitFor { vm.state.value.current != null && vm.state.value.messages.any { it.role == "assistant" && it.completedAt > 0 } && !vm.state.value.busy }
            waitFor { rows().drop(before).any { "terminalReconciliationMs" in it && "firstTextDrawMs" in it } }
            val observations = rows().drop(before)
            val latest = observations.last { "terminalReconciliationMs" in it && "firstTextDrawMs" in it }
            listOf("feedbackStateMs","optimisticDrawMs","policyVerifiedMs","promptSubmissionMs","acknowledgmentMs",
                "firstEventMs","firstTextReceivedMs","firstTextDrawMs","completionMs","terminalReconciliationMs","receivedToDrawP95Ms")
                .forEach { assertNotNull("Missing lifecycle mark $it",latest[it]) }
            assertTrue(latest["drawObservations"].n() > 0)
            val serialized = JsonArray(observations).toString()
            listOf("Synthetic timing probe",profile.id,profile.url,vm.state.value.current!!.id).forEach { assertFalse(serialized.contains(it)) }
            all += obj("scenario" to scenario.j(),"reports" to JsonArray(observations))
            File(output,"result.json").writeText(obj("scope" to "Synthetic fixture; Compose draw submission, not physical presentation or isolated client cost".j(),
                "samples" to JsonArray(all)).toString())
        }
        assertEquals(5,all.size)
        device.takeScreenshot(File(output,"final-visible-response.png"))
    }
}
