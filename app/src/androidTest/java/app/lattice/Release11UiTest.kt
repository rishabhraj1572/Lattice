package app.lattice

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import app.lattice.data.*
import app.lattice.ui.*
import java.io.File
import org.junit.*
import org.junit.Assert.*

/** Synthetic production composables only; no account, profile or server access. */
class Release11UiTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    @Before fun debugOnly() { assertEquals("app.lattice.debug",context.packageName) }
    private fun shot(name: String) {
        val file = File(context.getExternalFilesDir(null),"release-1.1/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG,100,it) }
    }
    private fun gradient(theme: String) {
        var clicks = 0
        ui.setContent { LatticeTheme(theme,"Default") {
            Box(Modifier.size(200.dp).background(MaterialTheme.colorScheme.background)) {
                Box(Modifier.fillMaxSize().background(if(theme == "Light") Color.Black else Color.White).testTag("Under fade").clickable { clicks++ })
                ConversationBottomFade(100.dp,Modifier.align(Alignment.BottomCenter))
            }
        } }
        val bitmap = ui.onRoot().captureToImage().asAndroidBitmap()
        fun brightness(y: Float): Int {
            val p = bitmap.getPixel(bitmap.width/2,(bitmap.height*y).toInt())
            return android.graphics.Color.red(p)+android.graphics.Color.green(p)+android.graphics.Color.blue(p)
        }
        val before = brightness(.49f); val early = brightness(.52f); val middle = brightness(.56f); val solid = brightness(.65f)
        if(theme == "Light") { assertTrue(before < early); assertTrue(early < middle); assertTrue(middle < solid) }
        else { assertTrue(before > early); assertTrue(early > middle); assertTrue(middle > solid) }
        assertEquals(solid,brightness(.95f))
        // The overlay itself has no click/scroll input and does not intercept it.
        ui.onNodeWithTag("Under fade").performTouchInput { click(percentOffset(.5f,.85f)) }
        ui.runOnIdle { assertEquals(1,clicks) }
        shot("bottom-fade-${theme.lowercase()}")
    }
    @Test fun bottomFadeIsSmoothThemeAwareAndNonInteractiveInLight() = gradient("Light")
    @Test fun bottomFadeIsSmoothThemeAwareAndNonInteractiveInDark() = gradient("Dark")

    @Test fun bottomFadeTracksInsetGrowthWithoutHidingTheTailOrBlockingScroll() {
        var inset by mutableStateOf(120.dp)
        var acknowledgements = 0
        val state = ChatState(conversationKey = "release11-scroll",messages = (1..30).map {
            ChatMessage("m$it",if(it % 2 == 0) "assistant" else "user",listOf(ContentBlock("text","Synthetic line $it\n" + "Readable sample.\n".repeat(3))))
        })
        ui.setContent { LatticeTheme("Light","Default") { Conversation(state,40.dp,inset,"",{},{},{},{},readable = true,onRead = { acknowledgements++ }) } }
        val list = ui.onNodeWithContentDescription("Conversation messages")
        fun checkGeometry() {
            val viewport = list.fetchSemanticsNode().boundsInRoot
            val fade = ui.onNodeWithTag("Conversation bottom fade").fetchSemanticsNode().boundsInRoot
            val density = context.resources.displayMetrics.density
            assertEquals(viewport.bottom,fade.bottom,1f)
            assertEquals(inset.value*density,fade.height,2f)
            val tail = ui.onAllNodesWithContentDescription("Copy message").fetchSemanticsNodes().last().boundsInRoot
            assertTrue("Tail controls must stay above the transparent fade edge",tail.bottom <= fade.top+2f)
            ui.onNodeWithText("Synthetic line 30").assertIsDisplayed()
        }
        ui.waitForIdle(); checkGeometry(); shot("tail-short-composer")
        ui.runOnIdle { inset = 260.dp }
        ui.waitForIdle(); checkGeometry(); shot("tail-tall-composer")
        val acknowledged = acknowledgements
        // Start inside the solid part of the scrim: scroll still reaches LazyColumn.
        list.performTouchInput { swipe(start = percentOffset(.8f,.93f),end = percentOffset(.8f,.35f),durationMillis = 600) }
        list.performTouchInput { swipeDown(durationMillis = 600) }
        list.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,"Reading earlier messages"))
        ui.waitForIdle(); assertEquals(acknowledged,acknowledgements)
        ui.onNodeWithContentDescription("Jump to latest").performClick()
        checkGeometry(); shot("tail-after-jump")
    }
    @Test fun incompleteTimingSaysUnavailableAndNeverRemainsThinkingAfterCompletion() {
        var busy by mutableStateOf(true)
        val response = ChatMessage("untimed","assistant",listOf(ContentBlock("tool",id = "untimed-tool",name = "read",status = "completed"),ContentBlock("text","Untimed answer.")))
        ui.setContent { LatticeTheme("Light","Default") { Conversation(ChatState(busy = busy,messages = listOf(response)),16.dp,100.dp,"",{},{},{},{}) } }
        ui.onNodeWithText("Thinking…").assertIsDisplayed()
        ui.runOnIdle { busy = false }
        ui.onNodeWithText("Thought · duration unavailable").assertIsDisplayed()
        ui.onNodeWithText("Thinking…").assertDoesNotExist()
        shot("completed-duration-unavailable")
    }
}
