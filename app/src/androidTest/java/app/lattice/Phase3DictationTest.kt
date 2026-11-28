package app.lattice

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.speech.SpeechRecognizer
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.lattice.data.*
import app.lattice.ui.*
import java.io.File
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TestName
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/** Real permission UI + Android SpeechRecognizer Binder, with fixed test-service callbacks.
 * No microphone/audio/network/backend. Synthetic callbacks are NOT genuine recognition acceptance.
 * Initial denial/grant cases require isolated debug microphone permission and flags reset by the host. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class Phase3DictationTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val name = TestName()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val device get() = UiDevice.getInstance(instrumentation)
    private val input get() = ui.onNodeWithContentDescription("Message input")
    private var state by mutableStateOf(ChatState(profile = ServerProfile(id = "dictation-synthetic"),conversationKey = "dictation-draft",
        connection = Connection(Engine.V2,"fixture",emptySet(),true)))
    private var active by mutableStateOf(true)
    private var visible by mutableStateOf(true)
    private var sent = 0
    private var creations = 0
    private val errors = mutableListOf<String>()
    private val controllers = mutableListOf<InlineDictation>()
    private var beforeFinalResult: () -> Unit = {}
    private val current get() = controllers.last()
    private val factory: (Context,(String) -> Unit,(String) -> Unit) -> InlineDictation = { context,result,error ->
        InlineDictation(context,{ text -> beforeFinalResult(); result(text) },error) { appContext ->
            creations++
            SpeechRecognizer.createSpeechRecognizer(appContext,ComponentName(instrumentation.context.packageName,"app.lattice.Phase3SpeechService"))
        }.also(controllers::add)
    }
    private fun service(method: String): Bundle = instrumentation.targetContext.contentResolver.call(
        Uri.parse("content://app.lattice.test.phase3speech"),method,null,null) ?: error("No synthetic speech provider")
    @Suppress("DEPRECATION")
    private fun serviceSnapshot(): String = service("stats").let { stats -> stats.keySet().sorted().joinToString { "$it=${stats.get(it)}" } }
    private fun waitFor(check: () -> Boolean) {
        try { ui.waitUntil(15_000,check) } catch(failure: Throwable) {
            evidence("wait-failure","phase=${controllers.lastOrNull()?.phase}\ndraft=${state.draft}\nerrors=$errors\n" +
                "stats=${serviceSnapshot()}\n${permissionSnapshot()}")
            throw failure
        }
    }
    private fun output(): File = File(InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        ?: File(instrumentation.targetContext.getExternalFilesDir(null),"phase3-dictation").path).apply { mkdirs() }
    private fun evidence(suffix: String,text: String) = File(output(),"${name.methodName}-$suffix.txt").writeText(text)
    private fun shot(suffix: String,settle: Boolean = true) {
        if(settle) { ui.waitForIdle(); SystemClock.sleep(350); device.waitForIdle(1_000) }
        assertTrue(device.takeScreenshot(File(output(),"${name.methodName}-$suffix.png")))
    }
    private fun permissionGranted() = ContextCompat.checkSelfPermission(ui.activity,Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    private fun permissionSnapshot(): String = listOf(ui.activity.packageName,instrumentation.context.packageName).joinToString("\n") { pkg ->
        "$pkg permission=${ui.activity.packageManager.checkPermission(Manifest.permission.RECORD_AUDIO,pkg)}\n" +
            device.executeShellCommand("cmd appops get $pkg RECORD_AUDIO")
    }
    private fun grantForLifecycleTest() {
        // a/b use the actual app/permission-controller UI; isolated ownership cases only need a grant.
        // The non-default test recognizer separately owns its normal foreground-service capability.
        if(!permissionGranted()) instrumentation.uiAutomation.grantRuntimePermission(ui.activity.packageName,Manifest.permission.RECORD_AUDIO)
        assertTrue(permissionGranted())
        evidence("permission-after-grant",permissionSnapshot())
    }
    private fun consent() {
        ui.onNodeWithContentDescription(if(state.draft.isEmpty()) "Voice input" else "Dictate message").performClick()
        ui.onNodeWithText("Dictate with Android").assertIsDisplayed()
        ui.onNodeWithText("may use its network service",substring = true).assertIsDisplayed()
        ui.onNodeWithText("not a conversation or automatic send",substring = true).assertIsDisplayed()
    }
    private fun start() {
        val count = service("stats").getInt("starts")
        consent(); ui.onNodeWithText("Continue").performClick()
        waitFor { service("stats").getInt("starts") == count + 1 }
        service("ready"); waitFor { current.phase == DictationPhase.Listening }
        // Binder/controller state can advance before the dialog is removed or BackHandler is committed.
        // Exercise the visible controls, not an unrendered intermediate composition.
        ui.onNodeWithText("Listening").assertIsDisplayed(); ui.waitForIdle()
        assertTrue(device.wait(Until.gone(By.text("Continue")),5_000))
    }
    private fun imeVisible(): Boolean {
        var visible = false
        ui.runOnIdle { visible = ViewCompat.getRootWindowInsets(ui.activity.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime()) == true }
        return visible
    }
    private fun assertReleased(controller: InlineDictation) {
        // cancel() followed by destroy() may produce onUnbind/onDestroy without onCancel.
        waitFor { controller.phase == DictationPhase.Idle && !service("stats").getBoolean("active") }
        val stats = service("stats")
        assertTrue(stats.getInt("cancels") + stats.getInt("unbinds") + stats.getInt("destroys") > 0)
    }
    private fun assertDraft(text: String) {
        assertEquals(text,state.draft)
        input.assertTextEquals(text)
        assertEquals("Transcription must never submit automatically",0,sent)
    }
    @Before fun setup() {
        // The separate Java-only service process never opens AudioRecord, but Android checks its permission chain.
        instrumentation.uiAutomation.grantRuntimePermission(instrumentation.context.packageName,Manifest.permission.RECORD_AUDIO)
        instrumentation.targetContext.startActivity(Intent().setComponent(ComponentName(instrumentation.context.packageName,
            "app.lattice.Phase3SpeechHostActivity")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        waitFor { service("stats").getBoolean("hostForeground") && ui.activity.lifecycle.currentState == Lifecycle.State.RESUMED }
        ui.waitForIdle()
        service("reset"); waitFor { service("stats").getInt("starts") == 0 }
        ui.setContent { LatticeTheme("Light","Default") {
            Box(Modifier.fillMaxSize().imePadding().padding(16.dp),contentAlignment = Alignment.BottomCenter) {
                if(visible) Composer(state,360.dp,active,onDraft = { state = state.copy(draft = it,draftRevision = state.draftRevision + 1) },
                    onDictationDraft = { expected,text ->
                        if(state.ownsDraft(expected)) { state = state.copy(draft = text,draftRevision = state.draftRevision + 1); true } else false
                    },onModels = {},onAttach = {},
                    onSend = { sent++ },onStop = {},onRemove = {},onVariant = {},onError = errors::add,dictationFactory = factory)
            }
        } }
    }
    @After fun cleanup() {
        try {
            if(ui.activity.lifecycle.currentState != Lifecycle.State.RESUMED) ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
            val phaseBeforeCleanup = controllers.lastOrNull()?.phase
            ui.runOnIdle { controllers.forEach(InlineDictation::cancel) }
            evidence("summary","Synthetic RecognitionService only; no audio recognition acceptance.\n" +
                "activityPackage=${ui.activity.packageName}\nservicePackage=${instrumentation.context.packageName}\n" +
                "phaseBeforeCleanup=$phaseBeforeCleanup\ndraft=${state.draft}\nstats=${serviceSnapshot()}\nrecognizerCreations=$creations\nautomaticSends=$sent\nerrors=$errors\n")
        } finally {
            // Never leave the capability host running if cancellation or evidence collection fails.
            service("stop-host"); waitFor { !service("stats").getBoolean("hostForeground") }
            evidence("host-stopped","foregroundActive=false\n")
        }
    }

    @Test fun aConsentCancellationAndActualPermissionDenialLeaveDraftAndSelectionUnchanged() {
        assertFalse("Reset isolated debug microphone permission and flags before the denial/grant cases",permissionGranted())
        input.performTextInput("Permission draft"); input.performTextInputSelection(TextRange(4))
        consent(); shot("disclosure"); ui.onNodeWithText("Cancel").performClick()
        assertEquals(0,creations); assertEquals(0,service("stats").getInt("starts"))
        consent(); ui.onNodeWithText("Continue").performClick()
        val deny = device.wait(Until.findObject(By.text("Don’t allow")),5_000)
            ?: device.wait(Until.findObject(By.text("Don't allow")),1_000)
            ?: throw AssertionError("Android microphone permission prompt did not appear")
        shot("permission-prompt",settle = false); deny.click()
        waitFor { errors.any { "not granted" in it } }
        assertFalse(permissionGranted()); assertEquals(0,creations); assertEquals(DictationPhase.Idle,current.phase)
        assertDraft("Permission draft")
        assertEquals(TextRange(4),input.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
    }
    @Test fun bActualPermissionGrantStopTranscribingAndFinalResultRemainEditableWithoutSend() {
        assertFalse("The ordered denial case must not grant microphone permission",permissionGranted())
        input.performTextInput("Before old after"); input.performTextInputSelection(TextRange(7,10))
        consent(); ui.onNodeWithText("Continue").performClick()
        val allow = device.wait(Until.findObject(By.text("While using the app")),5_000)
            ?: throw AssertionError("Android did not offer the microphone grant action")
        allow.click(); waitFor { permissionGranted() && service("stats").getInt("starts") == 1 }
        evidence("permission-after-ui-grant",permissionSnapshot())
        assertEquals(DictationPhase.Starting,current.phase); ui.onNodeWithText("Starting microphone…").assertIsDisplayed()
        shot("starting"); service("ready"); waitFor { current.phase == DictationPhase.Listening }
        service("levels"); waitFor { current.levels.size == 40 }
        assertEquals(0f,current.levels.minOrNull()!!,0f); assertEquals(1f,current.levels.maxOrNull()!!,0f)
        val levels = current.levels.toList(); service("nonfinite"); service("partial"); SystemClock.sleep(150)
        assertEquals(levels,current.levels.toList()); assertEquals("Before old after",state.draft)
        input.assertDoesNotExist(); shot("listening-synthetic-rms")
        ui.onNodeWithContentDescription("Complete dictation").performClick()
        waitFor { service("stats").getInt("stops") == 1 }
        assertEquals(DictationPhase.Transcribing,current.phase); ui.onNodeWithText("Transcribing…").assertIsDisplayed()
        ui.onNodeWithContentDescription("Complete dictation").assertDoesNotExist(); shot("transcribing")
        val stats = service("stats")
        assertTrue(stats.getBoolean("preferOffline")); assertFalse(stats.getBoolean("partialResults")); assertTrue(stats.getBoolean("hasLanguage"))
        service("result"); waitFor { current.phase == DictationPhase.Idle && state.draft == "Before synthetic dictation after" }
        assertDraft("Before synthetic dictation after")
        assertEquals(TextRange("Before synthetic dictation".length),input.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
        input.performTextInput(" edited"); assertDraft("Before synthetic dictation edited after")
        assertTrue(errors.isEmpty()); shot("editable-result")
    }
    @Test fun cCancelAndBackDiscardLateResultsAndErrorsWithoutChangingDraft() {
        grantForLifecycleTest(); input.performTextInput("Keep this draft")
        repeat(2) { index ->
            start()
            if(index == 0) ui.onNodeWithContentDescription("Cancel dictation").performClick() else {
                val keyboardWasVisible = imeVisible()
                evidence("back-before","imeVisible=$keyboardWasVisible\nphase=${current.phase}\nstats=${serviceSnapshot()}\n")
                device.pressBack()
                if(keyboardWasVisible) {
                    waitFor { !imeVisible() }
                    assertEquals("Native Android Back first dismisses the IME",DictationPhase.Listening,current.phase)
                    device.pressBack()
                }
            }
            try {
                assertReleased(current)
            } catch(failure: Throwable) {
                evidence("cancel-failure","index=$index\nphase=${current.phase}\nstats=${serviceSnapshot()}\n" +
                    device.executeShellCommand("dumpsys input_method").lineSequence().filter { line ->
                        listOf("mInputShown","mShowRequested","mImeWindowVis","mCurFocusedWindow","mCurAttribute").any(line::contains)
                    }.joinToString("\n"))
                shot("cancel-failure",settle = false)
                device.dumpWindowHierarchy(File(output(),"${name.methodName}-cancel-failure.xml"))
                throw failure
            }
            service("late-result"); service("late-error"); SystemClock.sleep(150)
            assertDraft("Keep this draft"); assertTrue(errors.isEmpty())
        }
    }
    @Test fun dInactiveNavigationAndCompositionDisposalCancelTheirSessions() {
        grantForLifecycleTest(); input.performTextInput("Navigation draft"); start()
        val inactiveController = current
        ui.runOnIdle { active = false }
        assertReleased(inactiveController)
        service("late-result"); ui.runOnIdle { active = true }; assertDraft("Navigation draft")
        start(); val disposedController = current
        ui.runOnIdle { visible = false }
        assertReleased(disposedController)
        service("late-result"); service("late-error"); SystemClock.sleep(150)
        ui.runOnIdle { visible = true }; assertDraft("Navigation draft"); assertTrue(errors.isEmpty())
    }
    @Test fun eConversationAndProfileSwitchesCannotReceiveOldRecognitionResults() {
        grantForLifecycleTest(); input.performTextInput("Original owner")
        repeat(2) { index ->
            start(); val old = current
            ui.runOnIdle {
                state = if(index == 0) state.copy(conversationKey = "other-conversation",draft = "Conversation draft")
                    else state.copy(profile = ServerProfile(id = "different-dictation-profile"),draft = "Profile draft")
            }
            assertReleased(old)
            service("late-result"); service("late-error"); SystemClock.sleep(150)
            assertDraft(if(index == 0) "Conversation draft" else "Profile draft"); assertTrue(errors.isEmpty())
        }
    }
    @Test fun fActivityStopCancelsRecognitionAndResumeDoesNotRestartMicrophone() {
        grantForLifecycleTest(); input.performTextInput("Background draft"); start(); val old = current
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        assertReleased(old)
        service("late-result"); service("late-error")
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED); ui.waitForIdle()
        assertDraft("Background draft"); assertEquals(1,creations); assertTrue(errors.isEmpty())
    }
    @Test fun gConcurrentDraftRestorationRejectsFinalTranscriptRatherThanOverwritingNewerText() {
        grantForLifecycleTest(); input.performTextInput("Old draft"); start()
        ui.runOnIdle { state = state.copy(draft = "Restored newer draft") }
        ui.waitForIdle() // Deliver the parent draft update before testing the later recognition result.
        service("end"); waitFor { current.phase == DictationPhase.Transcribing }
        service("result"); waitFor { current.phase == DictationPhase.Idle && errors.any { "newer draft is unchanged" in it } }
        assertDraft("Restored newer draft")
    }
    @Test fun hSpeechServiceErrorReturnsToEditableDraftWithoutFabricatedText() {
        grantForLifecycleTest(); input.performTextInput("Error draft"); start()
        service("error"); waitFor { current.phase == DictationPhase.Idle && errors.any { "could not transcribe" in it } }
        assertDraft("Error draft"); input.performTextInput(" still editable"); assertDraft("Error draft still editable")
    }
    @Test fun iUnrenderedExternalDraftUpdateCannotBeOverwrittenByFinalTranscript() {
        grantForLifecycleTest(); input.performTextInput("Old draft"); start()
        ui.runOnIdle {
            // The real Binder callback calls this immediately before Composer's result handler,
            // in the same main-thread turn: no recomposition can observe the newer parent yet.
            beforeFinalResult = {
                state = state.copy(draft = "Unrendered newer draft")
                evidence("same-turn-parent-update","draft=${state.draft}\nmainThread=${android.os.Looper.myLooper() == android.os.Looper.getMainLooper()}\n")
            }
        }
        service("result"); waitFor { current.phase == DictationPhase.Idle }; ui.waitForIdle()
        evidence("after-final-result","draft=${state.draft}\nerrors=$errors\nautomaticSends=$sent\n")
        assertDraft("Unrendered newer draft")
        assertTrue("The rejected result must explain that the newer draft is unchanged",errors.any { "newer draft is unchanged" in it })
    }
    @Test fun jFullSoftwareImeDictationControlsAndEditableResultStayAboveKeyboard() {
        Assume.assumeTrue("Full software IME is explicitly requested by the host",InstrumentationRegistry.getArguments().getString("fullIme") == "true")
        grantForLifecycleTest()
        fun fullKeyboardVisible(): Boolean = ui.runOnIdle {
            val decor = ui.activity.window.decorView
            val insets = ViewCompat.getRootWindowInsets(decor)
            val bottom = insets?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
            insets?.isVisible(WindowInsetsCompat.Type.ime()) == true && bottom >= 180 * ui.activity.resources.displayMetrics.density && bottom >= decor.height * .2f
        }
        input.performTouchInput { click() }
        // Both toolbar descriptions and the action below were observed, including cycle 40.
        val options = device.wait(Until.findObject(By.desc("More stylus options")),1_000)
            ?: device.wait(Until.findObject(By.desc("Open more keyboard options")),1_000)
        options?.let {
            if(!fullKeyboardVisible()) {
                it.click()
                val showKeyboard = device.wait(Until.findObject(By.text("Show on-screen keyboard")),2_000)
                    ?: throw AssertionError("Gboard did not offer its full on-screen keyboard")
                showKeyboard.click()
            }
        }
        waitFor { fullKeyboardVisible() }
        input.performTextInput("Full keyboard old draft"); input.performTextInputSelection(TextRange(14,17))
        fun assertKeyboardFit(stage: String) {
            waitFor { fullKeyboardVisible() }; ui.waitForIdle()
            val keyboardTop = ui.runOnIdle {
                val decor = ui.activity.window.decorView
                decor.height - ViewCompat.getRootWindowInsets(decor)!!.getInsets(WindowInsetsCompat.Type.ime()).bottom
            }
            val composer = ui.onNodeWithTag("Floating composer").fetchSemanticsNode().boundsInWindow
            assertTrue("Whole $stage composer is above the full IME",composer.bottom <= keyboardTop + 1f)
            assertTrue("Whole $stage composer is on screen",composer.top >= 0f)
            evidence("full-ime-$stage","keyboardTop=$keyboardTop\ncomposer=$composer\nphase=${current.phase}\nautomaticSends=$sent\n")
            shot("full-ime-$stage")
        }
        assertKeyboardFit("before"); start()
        ui.onNodeWithContentDescription("Cancel dictation").assertIsDisplayed()
        ui.onNodeWithContentDescription("Complete dictation").assertIsDisplayed(); assertKeyboardFit("listening")
        ui.onNodeWithContentDescription("Complete dictation").performClick()
        waitFor { current.phase == DictationPhase.Transcribing }; assertKeyboardFit("transcribing")
        service("result"); waitFor { current.phase == DictationPhase.Idle }
        assertDraft("Full keyboard synthetic dictation draft"); assertKeyboardFit("editable")
        input.assertIsFocused(); input.performTextInput(" edited")
        assertDraft("Full keyboard synthetic dictation edited draft")
    }
    @Test fun zRecordNativeRecognitionAvailabilityWithoutClaimingAudioRecognition() {
        evidence("native-availability","sdk=${Build.VERSION.SDK_INT}\n" +
            "recognitionAvailable=${SpeechRecognizer.isRecognitionAvailable(ui.activity)}\n" +
            "onDeviceAvailable=${Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(ui.activity)}\n" +
            "configuredService=${Settings.Secure.getString(ui.activity.contentResolver,"voice_recognition_service")}\n" +
            "No native audio input supplied; genuine microphone/transcription acceptance remains unverified.\n")
        assertEquals(0,creations); assertEquals(0,sent)
    }
}
