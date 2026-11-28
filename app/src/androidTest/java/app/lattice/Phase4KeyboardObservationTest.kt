package app.lattice

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.lattice.data.*
import app.lattice.ui.Composer
import app.lattice.ui.LatticeTheme
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Observe the actual keyboard menu, without changing or hiding any system setting. */
@RunWith(AndroidJUnit4::class)
class Phase4KeyboardObservationTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    @Test fun recordOfferedKeyboardActionsWithoutChangingSettings() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val device = UiDevice.getInstance(instrumentation)
        val output = File(instrumentation.targetContext.getExternalFilesDir(null),"phase4-keyboard-observation").apply { mkdirs() }
        var state by mutableStateOf(ChatState(profile = ServerProfile(id = "keyboard-observation"),conversationKey = "synthetic-keyboard",
            connection = Connection(Engine.V2,"fixture",emptySet(),true)))
        ui.setContent { LatticeTheme("Light","Default") {
            Box(Modifier.fillMaxSize().imePadding().padding(16.dp),contentAlignment = Alignment.BottomCenter) {
                Composer(state,360.dp,true,onDraft = { state = state.copy(draft = it,draftRevision = state.draftRevision + 1) },
                    onDictationDraft = { _,_ -> false },onModels = {},onAttach = {},onSend = {},onStop = {},onRemove = {},onVariant = {},onError = {})
            }
        } }
        ui.onNodeWithContentDescription("Message input").performTouchInput { click() }
        device.waitForIdle(2_000)
        fun record(stage: String) {
            device.dumpWindowHierarchy(File(output,"$stage.xml"))
            assertTrue(device.takeScreenshot(File(output,"$stage.png")))
            val geometry = ui.runOnIdle {
                val decor = ui.activity.window.decorView
                val insets = ViewCompat.getRootWindowInsets(decor)
                "imeVisible=${insets?.isVisible(WindowInsetsCompat.Type.ime())}\nimeBottomPx=${insets?.getInsets(WindowInsetsCompat.Type.ime())?.bottom}\nwindowHeightPx=${decor.height}\ndensity=${ui.activity.resources.displayMetrics.density}\n"
            }
            File(output,"$stage.txt").writeText(geometry)
        }
        record("before-options")
        val action = device.wait(Until.findObject(By.desc("More stylus options")),2_000)
            ?: device.wait(Until.findObject(By.desc("Open more keyboard options")),1_000)
        File(output,"offered-toolbar.txt").writeText(action?.contentDescription ?: "No recognised toolbar; inspect recorded keyboard geometry")
        if(action != null) {
            action.click(); device.waitForIdle(2_000); record("offered-menu")
            device.pressBack()
        }
    }
}
