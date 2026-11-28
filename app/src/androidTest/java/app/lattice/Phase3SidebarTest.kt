package app.lattice

import androidx.activity.ComponentActivity
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import app.lattice.ui.LatticeTheme
import app.lattice.ui.SlidingSidebar
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File

/** Pointer injection checks continuity, interruption and edge capture, not physical touch latency. */
@RunWith(AndroidJUnit4::class)
class Phase3SidebarTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private var open by mutableStateOf(false)
    private var sidebarTaps = 0
    private var contentTaps = 0
    private val codeScroll = ScrollState(0)
    @Before fun content() {
        ui.setContent { LatticeTheme("Light","Default") {
            SlidingSidebar(open,{ open = it },sidebar = {
                Box(Modifier.fillMaxSize().testTag("test-sidebar")) {
                    Box(Modifier.size(64.dp).testTag("test-sidebar-action").clickable { sidebarTaps++ })
                }
            }) {
                Box(Modifier.fillMaxSize().testTag("test-surface")) {
                    // Finger-tracking assertions use the neutral middle surface;
                    // a scrollable child has first refusal under Phase 5 arbitration.
                    Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(160.dp).horizontalScroll(codeScroll).testTag("test-code")) {
                        Text("Synthetic horizontal code line ".repeat(100),softWrap = false)
                    }
                    Box(Modifier.offset(x = 24.dp,y = 80.dp).size(32.dp).testTag("test-strip-tap").clickable { contentTaps++ })
                }
            }
        } }
        ui.waitForIdle()
    }
    private fun left() = ui.onNodeWithTag("test-surface").fetchSemanticsNode().boundsInRoot.left
    private fun width() = ui.onRoot().fetchSemanticsNode().boundsInRoot.width
    private fun shot(name: String) {
        val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = (if(output.isNullOrBlank()) File(context.getExternalFilesDir(null),"phase3-components") else File(output,"phase3-components")).apply { mkdirs() }
        assertTrue(UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).takeScreenshot(File(dir,"sidebar-$name.png")))
    }
    @Test fun edgeDragTracksFingerAndReversalWithoutSnappingToLogicalState() {
        ui.mainClock.autoAdvance = false
        val w = width()
        ui.onRoot().performTouchInput { down(Offset(width * .1f,height * .5f)); moveTo(Offset(width * .6f,height * .5f),200) }
        ui.mainClock.advanceTimeByFrame()
        val outward = left(); assertTrue("Drawer follows drag: $outward",outward > w * .3f)
        shot("drag-outward")
        ui.onRoot().performTouchInput { moveTo(Offset(width * .28f,height * .5f),200) }
        ui.mainClock.advanceTimeByFrame()
        val reversed = left(); assertTrue("Reversal is continuous: $outward -> $reversed",reversed < outward - w * .1f && reversed > 0f)
        shot("drag-reversed")
        ui.onRoot().performTouchInput { advanceEventTime(250); up() }
        ui.mainClock.advanceTimeBy(1500)
        assertFalse(open); assertEquals(0f,left(),2f)
    }
    @Test fun settlingCanBeCaughtAndDoesNotMoveUnderAStationaryFinger() {
        ui.mainClock.autoAdvance = false
        ui.runOnIdle { open = true }; ui.mainClock.advanceTimeBy(80)
        val initial = left(); val w = width(); assertTrue(initial > 0f && initial < w * .78f)
        ui.onRoot().performTouchInput { down(Offset((initial + w) / 2,height * .5f)) }
        ui.mainClock.advanceTimeBy(200)
        val caught = left(); ui.mainClock.advanceTimeBy(200)
        assertEquals("No settling drift while held",caught,left(),2f)
        shot("settle-caught")
        ui.onRoot().performTouchInput { moveBy(Offset(-width * .6f,0f),250); advanceEventTime(250); up() }
        ui.mainClock.advanceTimeBy(1500)
        assertFalse(open); assertEquals(0f,left(),2f)
    }
    @Test fun exposedPanelDragCanCloseTheDrawer() {
        ui.runOnIdle { open = true }; ui.waitForIdle()
        ui.onRoot().performTouchInput { down(Offset(width * .55f,height * .5f)); moveTo(Offset(width * .05f,height * .5f),400); advanceEventTime(250); up() }
        ui.waitForIdle(); assertFalse(open); assertEquals(0f,left(),2f)
    }
    @Test fun settledSidebarActionReceivesPointerTapsAfterOpeningAndReopening() {
        repeat(2) {
            ui.runOnIdle { open = true }; ui.waitForIdle()
            assertEquals(width() * .78f,left(),2f)
            ui.onNodeWithTag("test-sidebar-action").performClick()
            ui.runOnIdle { assertEquals("A completed settling job must not keep intercepting taps",it + 1,sidebarTaps) }
            ui.onNodeWithContentDescription("Close history").performClick(); ui.waitForIdle()
            assertFalse(open); assertEquals(0f,left(),2f)
        }
    }
    @Test fun closedCenterHorizontalScrollingIsNotCapturedAsSidebarDrag() {
        ui.onNodeWithTag("test-code").performTouchInput { swipe(Offset(width * .8f,height * .5f),Offset(width * .2f,height * .5f),500) }
        ui.waitForIdle(); assertTrue("Horizontal content owns its drag",codeScroll.value > 0)
        assertFalse(open); assertEquals(0f,left(),0f); ui.onNodeWithTag("test-sidebar").assertDoesNotExist()
    }
    @Test fun openingStripDoesNotSwallowTapsOnUnderlyingControls() {
        repeat(3) { ui.onNodeWithTag("test-strip-tap").performClick() }
        ui.runOnIdle { assertEquals(3,contentTaps); assertFalse(open) }
        assertEquals(0f,left(),0f)
    }
}
