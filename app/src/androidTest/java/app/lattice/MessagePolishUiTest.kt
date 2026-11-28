package app.lattice

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import app.lattice.data.*
import app.lattice.ui.*
import java.io.File
import org.junit.*
import org.junit.Assert.*

/** Synthetic production composables; never opens normal app settings or a real backend. */
class MessagePolishUiTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private var state by mutableStateOf(ChatState(conversationKey = "message-polish",current = ChatSession("synthetic")))
    private fun user() = ChatMessage("user","user",listOf(ContentBlock("text","Hello, Lattice")))
    private fun answer(id: String = "answer") = ChatMessage(id,"assistant",listOf(ContentBlock("text","A synthetic reply. ".repeat(12))),completedAt = 1)
    private fun content(theme: String = "Light",readable: Boolean = false,onRead: (ChatState) -> Unit = {}) {
        ui.setContent { LatticeTheme(theme,"Default") { Surface(Modifier.fillMaxSize()) {
            Conversation(state,16.dp,16.dp,"",{},{},{},{},readable,onRead)
        } } }
    }
    private fun shot(name: String): Bitmap {
        val image = ui.onRoot().captureToImage().asAndroidBitmap()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        File(context.getExternalFilesDir(null),"message-polish/$name.png").apply { parentFile!!.mkdirs() }
            .outputStream().use { image.compress(Bitmap.CompressFormat.PNG,100,it) }
        return image
    }
    private fun pixels(image: Bitmap,color: Int): Int {
        val values = IntArray(image.width*image.height); image.getPixels(values,0,image.width,0,0,image.width,image.height)
        return values.count { it == color }
    }
    @Before fun debugOnly() { assertEquals("app.lattice.debug",InstrumentationRegistry.getInstrumentation().targetContext.packageName) }
    @Test fun lightBubbleMatchesReferenceAndWaitIsOnlyOneBlueCircle() {
        state = state.copy(messages = listOf(user()),busy = true)
        content()
        ui.onAllNodesWithContentDescription("Waiting for response").assertCountEquals(1)
        ui.onNodeWithText("Processing…").assertDoesNotExist()
        ui.onNodeWithContentDescription("Loading chat messages").assertDoesNotExist()
        val image = shot("light-bubble-and-pulse")
        assertTrue(pixels(image,LightMessageColors.bubble.toArgb()) > 1000)
        assertTrue(pixels(image,LightMessageColors.pulse.toArgb()) > 10)
    }
    @Test fun darkBubbleUsesDeepBlueWithReadableLightText() {
        state = state.copy(messages = listOf(user()),busy = true)
        content("Dark")
        ui.onNodeWithText("Hello, Lattice").assertIsDisplayed()
        val image = shot("dark-bubble-and-pulse")
        assertTrue(pixels(image,DarkMessageColors.bubble.toArgb()) > 1000)
        assertTrue(pixels(image,DarkMessageColors.onBubble.toArgb()) > 10)
        assertTrue(pixels(image,DarkMessageColors.pulse.toArgb()) > 10)
    }
    @Test fun circleGrowsThenShrinksAndDisappearsWhenReplyArrives() {
        ui.mainClock.autoAdvance = false
        state = state.copy(messages = listOf(user()),busy = true)
        content()
        ui.mainClock.advanceTimeBy(32)
        fun count() = pixels(ui.onNodeWithContentDescription("Waiting for response").captureToImage().asAndroidBitmap(),LightMessageColors.pulse.toArgb())
        val small = count()
        ui.mainClock.advanceTimeBy(640); val big = count(); shot("pulse-expanded")
        ui.mainClock.advanceTimeBy(656); val smallAgain = count(); shot("pulse-contracted")
        assertTrue("Circle must visibly grow: $small -> $big",big > small*2)
        assertTrue("Circle must shrink: $big -> $smallAgain",big > smallAgain*2)
        File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null),"message-polish/pulse-pixels.json")
            .writeText("""{"small":$small,"large":$big,"smallAgain":$smallAgain,"measure":"exact accent-color pixel area, not device-independent diameter"}""")
        ui.runOnUiThread { state = state.copy(busy = false,messages = listOf(user(),answer())) }
        ui.mainClock.advanceTimeBy(64)
        ui.onNodeWithContentDescription("Waiting for response").assertDoesNotExist()
        ui.mainClock.autoAdvance = true
    }
    @Test fun thinkingTakesOverPulseWhileFetchSkeletonsStayUnchanged() {
        state = state.copy(loading = true)
        content()
        ui.onAllNodesWithContentDescription("Loading chat messages").assertCountEquals(3)
        ui.onNodeWithContentDescription("Waiting for response").assertDoesNotExist()
        ui.runOnIdle { state = state.copy(loading = false,busy = true,messages = listOf(
            ChatMessage("thinking","assistant",listOf(ContentBlock("reasoning","Synthetic summary",startedAt = 1))))) }
        ui.onNodeWithText("Thinking…").assertIsDisplayed()
        ui.onNodeWithContentDescription("Waiting for response").assertDoesNotExist()
        ui.onNodeWithText("Synthetic summary").assertDoesNotExist()
    }
    @Test fun unreadDotCoexistsWithRunningAndApprovalIndicatorsAndClearsIndependently() {
        state = state.copy(sessions = listOf(ChatSession("unread","Unread reply"),ChatSession("running","Running task"),ChatSession("read","Read reply")),
            unreadSessions = setOf("unread"),activeSessions = setOf("unread","running"),approvals = listOf(Approval("p","unread","Synthetic",emptyList(),"")))
        ui.setContent { LatticeTheme("Dark","Default") { Surface(Modifier.fillMaxSize()) { HistoryDrawer(state,{},{},{},{},{},{},{},{},{},{},{}) } } }
        ui.onAllNodesWithContentDescription("Unread on this device",useUnmergedTree = true).assertCountEquals(1)
        ui.onNodeWithContentDescription("Task running",useUnmergedTree = true).assertExists()
        ui.onNodeWithContentDescription("Approval needed",useUnmergedTree = true).assertExists()
        shot("history-device-unread")
        ui.runOnIdle { state = state.copy(unreadSessions = emptySet()) }
        ui.onNodeWithContentDescription("Unread on this device",useUnmergedTree = true).assertDoesNotExist()
        ui.onNodeWithContentDescription("Task running",useUnmergedTree = true).assertExists()
    }
    @Test fun coveredConversationDoesNotReportReadUntilVisible() {
        var visible by mutableStateOf(false)
        var reads = 0
        state = state.copy(messages = listOf(answer()),unreadSessions = setOf("synthetic"))
        ui.setContent { LatticeTheme("Light","Default") { Conversation(state,16.dp,16.dp,"",{},{},{},{},visible,{ reads++ }) } }
        ui.waitForIdle(); assertEquals(0,reads)
        ui.runOnIdle { visible = true }
        ui.waitUntil { reads > 0 }
    }
    @Test fun readingEarlierMessagesKeepsNewReplyUnreadUntilJumpToLatest() {
        var lastRead: ChatState? = null
        state = state.copy(messages = (1..24).map { answer("answer-$it") })
        content(readable = true,onRead = { lastRead = it })
        ui.waitUntil { lastRead != null }
        ui.onNodeWithContentDescription("Conversation messages").performScrollToIndex(0)
        ui.runOnIdle { lastRead = null; state = state.copy(messages = state.messages + answer("newest"),unreadSessions = setOf("synthetic")) }
        ui.waitForIdle(); assertNull(lastRead)
        ui.onNodeWithContentDescription("Jump to latest").performClick()
        ui.waitUntil { lastRead?.messages?.lastOrNull()?.id == "newest" }
        shot("jump-to-latest-read-boundary")
    }
}
