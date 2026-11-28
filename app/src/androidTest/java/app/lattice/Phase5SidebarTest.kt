package app.lattice

import androidx.activity.ComponentActivity
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.lattice.ui.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Real Compose pointer dispatch; deliberate parent inset catches mixed coordinates. */
@RunWith(AndroidJUnit4::class)
class Phase5SidebarTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private var open by mutableStateOf(false)
    private val vertical = ScrollState(0)
    private val horizontal = ScrollState(500)
    private var taps = 0
    @Before fun content() {
        ui.setContent { LatticeTheme("Light","Default") {
            Box(Modifier.fillMaxSize().padding(top = 80.dp)) {
                SlidingSidebar(open,{ open = it },sidebar = {
                    Box(Modifier.fillMaxSize()) { Text("P5 owned history",Modifier.testTag("history-action").clickable { taps++ }) }
                }) {
                    Box(Modifier.fillMaxSize().testTag("body")) {
                        Box(Modifier.fillMaxWidth().height(140.dp).testTag("broad-surface"))
                        Column(Modifier.padding(top = 160.dp).height(140.dp).fillMaxWidth().verticalScroll(vertical).testTag("vertical")) {
                            repeat(80) { Text("P5 vertical item $it",Modifier.height(32.dp)) }
                        }
                        Row(Modifier.padding(top = 320.dp).height(60.dp).fillMaxWidth().horizontalScroll(horizontal).testTag("code")) {
                            Text("P5 horizontally scrolling code ".repeat(100),softWrap = false)
                        }
                        Box(Modifier.padding(top = 420.dp).fillMaxWidth().height(64.dp).sidebarGestureExcluded().testTag("composer-exclusion"))
                        Text("Open",Modifier.testTag("open-button").clickable { open = true })
                    }
                }
            }
        } }
        ui.waitForIdle()
    }
    private fun left() = ui.onNodeWithTag("body").fetchSemanticsNode().boundsInRoot.left
    @Test fun broadMiddleDragTracksReversalAndSettlesByDistance() {
        ui.mainClock.autoAdvance = false
        ui.onNodeWithTag("broad-surface").performTouchInput {
            down(Offset(width*.32f,height*.7f)); moveTo(Offset(width*.88f,height*.7f),400)
        }
        ui.mainClock.advanceTimeByFrame()
        val outward = left(); assertTrue(outward > 0f)
        ui.onNodeWithTag("broad-surface").performTouchInput { moveBy(Offset(-width*.35f,0f),350) }
        ui.mainClock.advanceTimeByFrame(); assertTrue(left() < outward*.7f)
        ui.onNodeWithTag("broad-surface").performTouchInput { advanceEventTime(300); up() }
        ui.mainClock.advanceTimeBy(1500); assertFalse(open); assertEquals(0f,left(),2f)
        ui.onNodeWithTag("broad-surface").performTouchInput {
            down(Offset(width*.32f,height*.7f)); moveTo(Offset(width*.88f,height*.7f),500); advanceEventTime(300); up()
        }
        ui.mainClock.advanceTimeBy(1500); assertTrue(open)
    }
    @Test fun shortFastMiddleFlingOpensButSlowShortDragDoesNot() {
        ui.onNodeWithTag("broad-surface").performTouchInput {
            down(Offset(width*.36f,height*.7f)); moveTo(Offset(width*.55f,height*.7f),600); advanceEventTime(300); up()
        }
        ui.waitForIdle(); assertFalse(open)
        ui.onNodeWithTag("broad-surface").performTouchInput { swipe(Offset(width*.36f,height*.7f),Offset(width*.55f,height*.7f),80) }
        ui.waitForIdle(); assertTrue(open)
    }
    @Test fun verticalAndBidirectionalCodeScrollingKeepTheirGestures() {
        ui.onNodeWithTag("vertical").performTouchInput { swipeUp() }
        ui.waitForIdle(); assertTrue(vertical.value > 0); assertFalse(open)
        val initial = horizontal.value
        ui.onNodeWithTag("code").performTouchInput { swipeRight() }
        ui.waitForIdle(); assertTrue(horizontal.value < initial); assertFalse(open)
        ui.onNodeWithTag("code").performTouchInput { swipeLeft() }
        ui.waitForIdle(); assertTrue(horizontal.value > 0); assertFalse(open)
    }
    @Test fun composerExclusionUsesRootCoordinatesUnderAParentInset() {
        ui.onNodeWithTag("composer-exclusion").performTouchInput { swipe(Offset(width*.28f,height*.5f),Offset(width*.9f,height*.5f),250) }
        ui.waitForIdle(); assertFalse(open); assertEquals(0f,left(),2f)
    }
    @Test fun reservedBackEdgeAndMultitouchDoNotOpenHistory() {
        ui.onNodeWithTag("broad-surface").performTouchInput { swipe(Offset(3f,height*.6f),Offset(width*.8f,height*.6f),300) }
        ui.waitForIdle(); assertFalse(open)
        ui.onNodeWithTag("broad-surface").performTouchInput {
            down(0,Offset(width*.35f,height*.5f)); down(1,Offset(width*.45f,height*.5f))
            moveBy(0,Offset(width*.4f,0f),200); up(0); up(1)
        }
        ui.waitForIdle(); assertFalse(open)
    }
    @Test fun cancellationAndExternalTargetChangeReleaseThePointerOwner() {
        ui.mainClock.autoAdvance = false
        ui.onNodeWithTag("broad-surface").performTouchInput { down(Offset(width*.3f,height*.7f)); moveBy(Offset(width*.2f,0f),300) }
        ui.mainClock.advanceTimeByFrame(); assertTrue(left() > 0f)
        ui.runOnIdle { open = true }; ui.mainClock.advanceTimeBy(1500)
        ui.onNodeWithTag("broad-surface").performTouchInput { cancel() }
        ui.mainClock.advanceTimeBy(1500); assertTrue(open)
        ui.mainClock.autoAdvance = true
        ui.onNodeWithTag("history-action").performTouchInput { click() }; assertEquals(1,taps)
        ui.onNodeWithContentDescription("Close history").performClick(); ui.waitForIdle(); assertFalse(open)
        ui.onNodeWithTag("open-button").performTouchInput { click() }; ui.waitForIdle(); assertTrue(open)
    }
}
