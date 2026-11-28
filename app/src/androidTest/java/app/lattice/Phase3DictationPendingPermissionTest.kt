package app.lattice

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.lattice.data.ServerProfile
import app.lattice.ui.*
import java.io.File
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Run each concrete class in its own fresh Gradle install: permission is granted via Android UI once.
 * No recognizer/audio/service/backend is used; any unexpected recognizer start fails the case. */
abstract class Phase3DictationPendingPermissionCase(private val change: String) {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val device get() = UiDevice.getInstance(instrumentation)
    private var state by mutableStateOf(ChatState(profile = ServerProfile(id = "pending-original"),conversationKey = "pending-draft",draft = "Original permission draft"))
    private var active by mutableStateOf(true)
    private var recognizerStarts = 0
    private var automaticSends = 0
    private val controllers = mutableListOf<InlineDictation>()
    private val errors = mutableListOf<String>()
    private val factory: (android.content.Context,(String) -> Unit,(String) -> Unit) -> InlineDictation = { context,result,error ->
        InlineDictation(context,result,error) {
            recognizerStarts++
            throw IllegalStateException("An invalidated pending permission must never start a recognizer")
        }.also(controllers::add)
    }
    @Composable private fun Content() {
        LatticeTheme("Light","Default") {
            Box(Modifier.fillMaxSize().imePadding().padding(16.dp),contentAlignment = Alignment.BottomCenter) {
                Composer(state,360.dp,active,onDraft = { state = state.copy(draft = it,draftRevision = state.draftRevision + 1) },
                    onDictationDraft = { expected,text ->
                        if(state.ownsDraft(expected)) { state = state.copy(draft = text,draftRevision = state.draftRevision + 1); true } else false
                    },onModels = {},onAttach = {},onSend = { automaticSends++ },onStop = {},onRemove = {},onVariant = {},onError = errors::add,
                    dictationFactory = factory)
            }
        }
    }
    private fun output() = File(InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        ?: File(instrumentation.targetContext.getExternalFilesDir(null),"phase3-pending-permission").path).apply { mkdirs() }
    @Before fun setup() {
        assertEquals("Each pending-permission class needs a fresh debug install",PackageManager.PERMISSION_DENIED,
            ContextCompat.checkSelfPermission(ui.activity,Manifest.permission.RECORD_AUDIO))
        ui.setContent { Content() }
    }
    @After fun cleanup() {
        ui.runOnIdle { controllers.forEach(InlineDictation::cancel) }
        File(output(),"$change-summary.txt").writeText("scenario=$change\ndraft=${state.draft}\nrecognizerStarts=$recognizerStarts\nautomaticSends=$automaticSends\nerrors=$errors\n")
    }
    @Test fun grantingAnInvalidatedPendingPermissionCannotStartDictation() {
        ui.onNodeWithContentDescription("Dictate message").performClick()
        ui.onNodeWithText("Continue").performClick()
        assertTrue("Actual Android microphone permission prompt is visible",device.wait(Until.hasObject(By.text("While using the app")),5_000))
        assertTrue(device.takeScreenshot(File(output(),"$change-pending.png")))
        when(change) {
            "recreation" -> {
                // The real permission dialog legitimately keeps the activity PAUSED.
                // ActivityScenario.recreate() waits for RESUMED and cannot return until
                // that dialog is granted. Request native recreation and observe the new
                // instance without dismissing or bypassing the pending grant.
                val previous = ui.activity
                instrumentation.runOnMainSync { previous.recreate() }
                var replacement: ComponentActivity? = null
                ui.waitUntil(10_000) {
                    instrumentation.runOnMainSync {
                        replacement = listOf(Stage.CREATED,Stage.STARTED,Stage.RESUMED,Stage.PAUSED)
                            .flatMap { ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(it) }
                            .filterIsInstance<ComponentActivity>().firstOrNull { it !== previous && it.javaClass == previous.javaClass }
                    }
                    replacement != null
                }
                instrumentation.runOnMainSync { replacement!!.setContent { Content() } }
                File(output(),"recreation-observed.txt").writeText("newActivityInstance=${replacement !== previous}\noldDestroyed=${previous.isDestroyed}\npendingGrantStillVisible=${device.hasObject(By.text("While using the app"))}\n")
            }
            else -> instrumentation.runOnMainSync {
                state = when(change) {
                    "profile" -> state.copy(profile = ServerProfile(id = "pending-other"),draft = "New profile permission draft",draftRevision = state.draftRevision + 1)
                    "conversation" -> state.copy(conversationKey = "other-draft",draft = "New conversation permission draft",draftRevision = state.draftRevision + 1)
                    else -> state.also { active = false }
                }
            }
        }
        ui.waitForIdle()
        val allow = device.wait(Until.findObject(By.text("While using the app")),5_000)
            ?: throw AssertionError("Actual pending grant action disappeared before it could be delivered")
        allow.click()
        ui.waitUntil(5_000) { ContextCompat.checkSelfPermission(ui.activity,Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED }
        assertTrue(device.wait(Until.gone(By.text("While using the app")),5_000))
        ui.waitForIdle(); SystemClock.sleep(500); ui.waitForIdle()
        val expected = when(change) {
            "profile" -> "New profile permission draft"
            "conversation" -> "New conversation permission draft"
            else -> "Original permission draft"
        }
        ui.onNodeWithContentDescription("Message input").assertTextEquals(expected)
        assertEquals(expected,state.draft); assertEquals(0,recognizerStarts); assertEquals(0,automaticSends)
        assertTrue(controllers.all { it.phase == DictationPhase.Idle }); assertTrue(errors.isEmpty())
        ui.onNodeWithContentDescription("Cancel dictation").assertDoesNotExist()
        assertTrue(device.takeScreenshot(File(output(),"$change-granted-without-start.png")))
    }
}

@RunWith(AndroidJUnit4::class) class Phase3DictationPendingProfileTest: Phase3DictationPendingPermissionCase("profile")
@RunWith(AndroidJUnit4::class) class Phase3DictationPendingConversationTest: Phase3DictationPendingPermissionCase("conversation")
@RunWith(AndroidJUnit4::class) class Phase3DictationPendingNavigationTest: Phase3DictationPendingPermissionCase("navigation")
@RunWith(AndroidJUnit4::class) class Phase3DictationPendingRecreationTest: Phase3DictationPendingPermissionCase("recreation")
