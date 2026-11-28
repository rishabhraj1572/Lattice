package app.lattice

import android.os.Process
import android.os.SystemClock
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import app.lattice.data.*
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Actual settings/composer, persisted preferences and synthetic V2 execution; no live provider. */
@RunWith(AndroidJUnit4::class)
class Phase3PreferencesTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private lateinit var vm: ChatViewModel
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val device get() = UiDevice.getInstance(instrumentation)
    private val settings get() = (ui.activity.application as LatticeApplication).settings
    private var originalDiagnostics = "false"
    private var privacyVisits = 0
    private val profile = ServerProfile(id = "phase3-preferences-${UUID.randomUUID()}",name = "Phase3 preferences · synthetic",url = "http://10.0.2.2:4103",allowLocalHttp = true)
    private val scope get() = LocalCache.scope(profile)
    private fun fixture() = OpenCodeApi(profile)
    private fun control(path: String,value: JsonObject = obj()) = runBlocking { fixture().call("/test/$path","POST",value,scoped = false) }
    private fun metrics() = runBlocking { fixture().call("/test/metrics",scoped = false).o() }
    private fun waitFor(check: () -> Boolean) = ui.waitUntil(20_000,check)
    private fun timingRows(): List<JsonObject> = device.executeShellCommand("logcat -d -v raw --pid=${Process.myPid()} -s LatticeTiming:I '*:S'")
        .lineSequence().mapNotNull { line -> runCatching { wireJson.parseToJsonElement(line).jsonObject }.getOrNull() }.toList()
    private fun privacy() {
        val visit = ++privacyVisits
        ui.onNodeWithContentDescription("Open history").performClick()
        ui.waitForIdle()
        capture("diagnostics-history-before-settings-$visit")
        evidence("diagnostics-history-semantics-$visit.txt",ui.onRoot().printToString())
        ui.onNodeWithContentDescription("Settings").performClick()
        capture("diagnostics-after-settings-tap-$visit")
        try {
            waitFor { ui.onAllNodesWithContentDescription("Close settings").fetchSemanticsNodes().size == 1 }
        } catch(failure: Throwable) {
            capture("diagnostics-settings-navigation-failure-$visit")
            device.dumpWindowHierarchy(File(outputDirectory(),"diagnostics-settings-navigation-failure-$visit.xml"))
            throw failure
        }
        capture("diagnostics-settings-before-privacy-$visit")
        ui.onNodeWithText("Privacy & storage").performScrollTo().performClick()
    }
    private fun closePrivacy() {
        ui.onNodeWithText("Done").performClick()
        ui.onNodeWithContentDescription("Close settings").performClick()
    }
    private fun capture(name: String) {
        // Evidence only: allow Compose and Android dialog/window draws to settle.
        // This pause is outside measured sends and is never a latency assertion.
        ui.waitForIdle()
        SystemClock.sleep(350)
        device.waitForIdle(1_000)
        assertTrue(device.takeScreenshot(File(outputDirectory(),"$name.png")))
    }
    private fun outputDirectory(): File = File(InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        ?: File(instrumentation.targetContext.getExternalFilesDir(null),"phase3-preferences").path).apply { mkdirs() }
    private fun evidence(name: String,text: String) = File(outputDirectory(),name).writeText(text)
    @Before fun setup() {
        control("reset")
        originalDiagnostics = runBlocking { settings.string("diagnostics","false") }
        vm = ViewModelProvider(ui.activity)[ChatViewModel::class.java]
        waitFor { vm.state.value.ready }
        ui.runOnIdle { vm.diagnostics(false); vm.selectProfile(profile,true) }
        waitFor { vm.state.value.profile?.id == profile.id && vm.state.value.connected && !vm.state.value.loading }
        waitFor { runBlocking { settings.string("diagnostics") } == "false" }
        ui.runOnIdle { vm.newChat() }
    }
    @After fun cleanup() {
        control("release-ack"); control("release")
        if(::vm.isInitialized) ui.runOnIdle { vm.diagnostics(originalDiagnostics == "true") }
        waitFor { runBlocking { settings.string("diagnostics") } == originalDiagnostics }
    }

    @Test fun supportedVariantPersistsAcrossNavigationAndIsAppliedToEachV2Prompt() {
        control("config",obj("holdPhases" to JsonArray(listOf("start".j()))))
        ui.runOnIdle { vm.selectModel(vm.state.value.discovery.models.single()); vm.draft("Synthetic thoughtful variant prompt") }
        ui.onNodeWithContentDescription("Reasoning variant: Server default").performClick()
        ui.onNodeWithContentDescription("Server-supported model variants").assertIsDisplayed()
        ui.onNodeWithText("thoughtful").performClick()
        assertEquals("thoughtful",vm.state.value.variant)
        waitFor { runBlocking { settings.string("preferences.$scope.new") }.contains("thoughtful") }
        ui.onNode(hasText("thoughtful") and hasClickAction()).assertIsSelected()
        ui.onNodeWithContentDescription("Model variant").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,"thoughtful"))
        capture("variant-thoughtful-selected")
        ui.onNodeWithContentDescription("Close reasoning selector").performClick()
        ui.runOnIdle { vm.send() }
        waitFor { !vm.state.value.sending && metrics()["promptsAccepted"].n() == 1L }
        assertEquals(listOf("thoughtful"),metrics()["promptVariants"].a().map { it.s() })
        waitFor { vm.state.value.busy }
        ui.runOnIdle { vm.selectVariant("fast") }
        assertEquals("thoughtful",vm.state.value.variant)
        control("release")
        waitFor { !vm.state.value.busy && vm.state.value.messages.any { it.role == "assistant" && it.completedAt > 0 } }
        val session = vm.state.value.current!!
        ui.runOnIdle { vm.selectVariant("fast") }
        waitFor { runBlocking { settings.string("preferences.$scope.${session.id}") }.contains("fast") }
        ui.runOnIdle { vm.newChat(); vm.openSession(session) }
        waitFor { !vm.state.value.loading && vm.state.value.variant == "fast" }
        ui.runOnIdle { vm.draft("Synthetic fast variant prompt"); vm.send() }
        waitFor { !vm.state.value.sending && metrics()["promptsAccepted"].n() == 2L }
        assertEquals(listOf("thoughtful","fast"),metrics()["promptVariants"].a().map { it.s() })
        assertNull(vm.state.value.error)
    }
    @Test fun serverDefaultOffersNoInventedVariantAndRejectsUnsupportedValues() {
        ui.runOnIdle { vm.selectModel(null); vm.selectVariant("invented-effort"); vm.draft("Synthetic server default draft") }
        assertEquals("",vm.state.value.variant)
        ui.onNodeWithContentDescription("Add attachments or choose model").performClick()
        ui.onNodeWithText("Reasoning / model variant").assertDoesNotExist()
        device.pressBack()
        ui.runOnIdle { vm.selectModel(vm.state.value.discovery.models.single()); vm.selectVariant("invented-effort") }
        assertEquals("",vm.state.value.variant)
        ui.onNodeWithContentDescription("Reasoning variant: Server default").performClick()
        ui.onNodeWithText("thoughtful").assertIsDisplayed(); ui.onNodeWithText("fast").assertIsDisplayed()
        ui.onNodeWithText("invented-effort").assertDoesNotExist()
        assertEquals(setOf("thoughtful","fast"),vm.state.value.model!!.variants.toSet())
    }
    @Test fun disclosedDiagnosticsPersistAndAttributeRealDrawCompletionAndReconciliationWithoutContent() {
        privacy()
        val toggle = ui.onNodeWithContentDescription("Interaction timing diagnostics")
        toggle.assertIsOff()
        ui.onNodeWithText("Off by default.",substring = true).performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("not physical display",substring = true).assertIsDisplayed()
        capture("diagnostics-disclosure-off")
        toggle.performClick(); toggle.assertIsOn()
        waitFor { InteractionMetrics.enabled && runBlocking { settings.string("diagnostics") } == "true" }
        closePrivacy()
        val before = timingRows().size
        ui.runOnIdle { vm.selectModel(vm.state.value.discovery.models.single()); vm.draft("Synthetic private timing prompt must never be logged"); vm.send() }
        waitFor { !vm.state.value.sending && !vm.state.value.busy && vm.state.value.messages.any { it.role == "assistant" && it.completedAt > 0 } }
        waitFor { timingRows().drop(before).any { "terminalReconciliationMs" in it && "reconciliationMs" in it && "firstTextDrawMs" in it } }
        val rows = timingRows().drop(before)
        val final = rows.last { "terminalReconciliationMs" in it && "firstTextDrawMs" in it }
        listOf("feedbackStateMs","optimisticDrawMs","promptSubmissionMs","acknowledgmentMs","firstBackendActivityMs","firstTextReceivedMs","firstTextDrawMs","completionMs","reconciliationMs","terminalReconciliationMs").forEach {
            assertTrue("Missing actual integration milestone: $it",it in final)
        }
        assertTrue(final["optimisticDrawMs"]!!.jsonPrimitive.double >= 0)
        assertTrue(final["drawObservations"].n() > 0)
        assertTrue(final["completionMs"]!!.jsonPrimitive.double <= final["terminalReconciliationMs"]!!.jsonPrimitive.double)
        val allowedText = setOf("clock","drawMeaning","drawCoverage")
        rows.forEach { row -> row.forEach { (key,value) ->
            if(key in allowedText) assertTrue(value.jsonPrimitive.isString)
            else assertNotNull("Only numeric timing/count/sample fields may be emitted",value.jsonPrimitive.doubleOrNull)
        } }
        val serialized = rows.joinToString("\n")
        listOf("Synthetic private timing",profile.url,profile.id,vm.state.value.current!!.id,vm.state.value.model!!.key,vm.state.value.sendingToken.takeIf { it.isNotBlank() } ?: "local-").forEach {
            assertFalse("Timing logs must not contain content or identities",serialized.contains(it))
        }
        InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let { path ->
            File(path).apply { mkdirs() }.resolve("diagnostics-integration-timing-only.json").writeText(JsonArray(rows).toString())
        }
        ui.activityRule.scenario.recreate()
        vm = ViewModelProvider(ui.activity)[ChatViewModel::class.java]
        waitFor { vm.state.value.ready && vm.state.value.connected && !vm.state.value.loading }
        assertTrue(vm.state.value.diagnostics); assertTrue(InteractionMetrics.enabled)
        privacy(); ui.onNodeWithContentDescription("Interaction timing diagnostics").assertIsOn()
        capture("diagnostics-disclosure-enabled-after-recreation")
        ui.onNodeWithContentDescription("Interaction timing diagnostics").performClick()
        waitFor { !InteractionMetrics.enabled && runBlocking { settings.string("diagnostics") } == "false" }
        closePrivacy()
        SystemClock.sleep(400)
        val disabledCount = timingRows().size
        ui.runOnIdle { vm.newChat(); vm.draft("Synthetic disabled diagnostics prompt"); vm.send() }
        waitFor { !vm.state.value.sending && !vm.state.value.busy && metrics()["promptsAccepted"].n() == 2L }
        SystemClock.sleep(500)
        assertEquals("Disabled sends must not emit timing logs",disabledCount,timingRows().size)
    }
    @Test fun disablingAndChangingConnectionsInvalidateQueuedSamplesAndAssociations() {
        ui.runOnIdle { vm.diagnostics(true) }
        waitFor { runBlocking { settings.string("diagnostics") } == "true" }
        val before = timingRows().size
        ui.runOnIdle {
            InteractionMetrics.begin("synthetic-cleared-token")
            InteractionMetrics.bind("synthetic-cleared-token","synthetic-cleared-session")
            InteractionMetrics.mark("synthetic-cleared-token","promptSubmission")
            InteractionMetrics.report("synthetic-cleared-token")
            vm.diagnostics(false)
        }
        SystemClock.sleep(400)
        assertEquals(before,timingRows().size)
        val next = profile.copy(id = "phase3-next-${UUID.randomUUID()}")
        ui.runOnIdle {
            vm.diagnostics(true)
            InteractionMetrics.begin("synthetic-old-connection-token")
            InteractionMetrics.bind("synthetic-old-connection-token","synthetic-old-connection-session")
            InteractionMetrics.mark("synthetic-old-connection-token","promptSubmission")
            InteractionMetrics.report("synthetic-old-connection-token")
            vm.selectProfile(next,true)
        }
        waitFor { vm.state.value.profile?.id == next.id && vm.state.value.connected && !vm.state.value.loading }
        ui.runOnIdle {
            InteractionMetrics.mark("synthetic-old-connection-token","completion")
            InteractionMetrics.received("synthetic-old-connection-session","synthetic-message","session.execution.succeeded",InteractionMetrics.now(),true)
            InteractionMetrics.report("synthetic-old-connection-token")
        }
        SystemClock.sleep(400)
        assertEquals("Old connection samples and pending reports must be discarded",before,timingRows().size)
        assertTrue(vm.state.value.diagnostics); assertTrue(InteractionMetrics.enabled)
    }
}
