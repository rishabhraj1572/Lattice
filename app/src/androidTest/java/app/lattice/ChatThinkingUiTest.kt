package app.lattice

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lattice.data.*
import app.lattice.ui.*
import java.io.File
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Production conversation UI with synthetic state only; no saved profiles or backend. */
@RunWith(AndroidJUnit4::class)
class ChatThinkingUiTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private var state by mutableStateOf(ChatState(conversationKey = "chat-thinking"))
    private fun tool(index: Int,status: String = "completed") = ContentBlock("tool",id = "tool-$index",name = "shell",status = status,
        input = "Synthetic command $index",output = "Synthetic result $index",startedAt = 100,completedAt = if(status == "completed") 300 else 0,
        progress = "Synthetic step $index")
    private fun assistant(id: String,blocks: List<ContentBlock>,attempt: Int = 0) =
        ChatMessage(id,"assistant",blocks,time = 100,completedAt = 300,retryAttempt = attempt)
    private fun user(id: String,text: String) = ChatMessage(id,"user",listOf(ContentBlock("text",text)))
    private fun conversation() = ui.setContent { LatticeTheme("Light","Default") { Conversation(state,16.dp,16.dp,"",{},{},{},{}) } }
    private fun header() = ui.onNodeWithContentDescription("Response activity details")
    private fun shot(name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.getExternalFilesDir(null),"chat-thinking/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG,100,it) }
    }
    @Before fun debugOnly() { assertEquals("app.lattice.debug",InstrumentationRegistry.getInstrumentation().targetContext.packageName) }

    @Test fun sixToolStepsStayInsideOneCompactCollapsedThinkingRow() {
        state = state.copy(messages = listOf(user("u","Find my example account")) + (1..6).map {
            assistant("a-$it",listOf(tool(it)))
        } + assistant("answer",listOf(ContentBlock("text","Your example account is ready."))))
        conversation()
        ui.onAllNodesWithContentDescription("Response activity details").assertCountEquals(1)
        header().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,"Collapsed"))
        ui.onNodeWithText("Thought for 0.2 seconds").assertIsDisplayed()
        ui.onNodeWithText("Find my example account").assertIsDisplayed()
        val answer = ui.onNodeWithText("Your example account is ready.").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val thinking = header().fetchSemanticsNode().boundsInRoot
        val density = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
        assertTrue("Hidden tool-only steps must not leave empty rows",answer.top-thinking.bottom < 60*density)
        ui.onAllNodesWithContentDescription("Show tool details").assertCountEquals(0)
        ui.onAllNodesWithText("Server activity",substring = true).assertCountEquals(0)
        shot("chat-collapsed-six-tools")
        header().performClick()
        ui.onAllNodesWithContentDescription("Show tool details").assertCountEquals(6)
        ui.onNodeWithContentDescription("Conversation messages").performScrollToIndex(1)
        shot("chat-expanded-six-tools")
        header().performClick()
        ui.onAllNodesWithContentDescription("Show tool details").assertCountEquals(0)
        ui.onNodeWithText("Your example account is ready.").assertIsDisplayed()
    }

    @Test fun liveToolAndFailureDetailsRemainInsideThinkingThroughCompletion() {
        val reasoning = ContentBlock("reasoning","Synthetic provider-exposed summary.",id = "reasoning",startedAt = 100)
        state = state.copy(busy = true,messages = listOf(assistant("live",listOf(reasoning,tool(1,"pending"))).copy(completedAt = 0)))
        conversation()
        ui.onNodeWithText("Thinking…").assertIsDisplayed()
        ui.onAllNodesWithContentDescription("Show tool details").assertCountEquals(0)
        ui.runOnIdle { state = state.copy(messages = listOf(state.messages.single().copy(blocks = listOf(reasoning,tool(1,"running"))))) }
        header().performClick()
        ui.onNodeWithText("Synthetic provider-exposed summary.").assertIsDisplayed()
        ui.onNodeWithText("Run command · Running").assertIsDisplayed()
        ui.onNodeWithContentDescription("Show tool details").performClick()
        ui.onNodeWithText("Synthetic command 1",substring = true).assertExists()
        ui.runOnIdle { state = state.copy(busy = false,messages = listOf(assistant("live",listOf(
            reasoning.copy(completedAt = 250),tool(1).copy(status = "error",output = "Synthetic command failed; no real action occurred."),
             ContentBlock("text","A clear final answer remains outside Thinking."))))) }
        ui.onNodeWithText("Thought for 0.2 seconds").assertIsDisplayed()
        header().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,"Expanded"))
        ui.onNodeWithText("Run command · Failed").assertExists()
        ui.onNodeWithText("Synthetic command failed; no real action occurred.",substring = true).assertExists()
        ui.onNodeWithContentDescription("Conversation messages").performScrollToIndex(0)
        header().performClick()
        ui.onNodeWithText("A clear final answer remains outside Thinking.").assertIsDisplayed()
        ui.onNodeWithText("Run command · Failed").assertDoesNotExist()
        ui.onNodeWithText("Synthetic provider-exposed summary.").assertDoesNotExist()
        shot("chat-completed-after-live-failure")
    }

    @Test fun expansionAndNestedDetailsSurviveSavedStateRestoration() {
        state = state.copy(messages = listOf(assistant("restored",listOf(tool(1),ContentBlock("text","Restored answer.")))))
        val restoration = StateRestorationTester(ui)
        restoration.setContent { LatticeTheme("Light","Default") { Conversation(state,16.dp,16.dp,"",{},{},{},{}) } }
        header().performClick()
        ui.onNodeWithContentDescription("Show tool details").performClick()
        restoration.emulateSavedInstanceStateRestore()
        header().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,"Expanded"))
        ui.onNodeWithContentDescription("Hide tool details").assertIsDisplayed()
        ui.onNodeWithText("Synthetic result 1",substring = true).assertExists()
        header().performClick()
        restoration.emulateSavedInstanceStateRestore()
        header().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,"Collapsed"))
        ui.onNodeWithText("Thought for 0.2 seconds").assertIsDisplayed()
        ui.onAllNodesWithContentDescription("Show tool details").assertCountEquals(0)
        ui.onAllNodesWithContentDescription("Hide tool details").assertCountEquals(0)
        ui.onNodeWithText("Restored answer.").assertIsDisplayed()
    }

    @Test fun workKeepsItsInlineTimelineWithoutDuplicatingNestedTools() {
        state = state.copy(mode = ConversationMode.Work,messages = listOf(assistant("work",listOf(tool(1),tool(2),ContentBlock("text","Work answer.")))))
        conversation()
        ui.onAllNodesWithContentDescription("Show tool details").assertCountEquals(2)
        ui.onAllNodesWithText("Run command · Done").assertCountEquals(2)
        ui.onNodeWithText("Thinking").assertDoesNotExist()
        header().performClick()
        ui.onAllNodesWithContentDescription("Show tool details").assertCountEquals(2)
        ui.onNodeWithText("Work answer.").assertIsDisplayed()
        shot("work-inline-timeline-unchanged")
    }

    @Test fun newInputAndExplicitRetryKeepSeparateThinkingGroups() {
        state = state.copy(messages = listOf(user("u1","First question"),assistant("a1",listOf(tool(1))),
            assistant("a2",listOf(ContentBlock("text","First answer."))),user("u2","Second question"),
            assistant("b1",listOf(tool(2))),assistant("b2",listOf(ContentBlock("text","Second answer."))),
            assistant("retry",listOf(tool(3),ContentBlock("text","Retried answer.")),attempt = 1)))
        conversation()
        ui.onAllNodesWithContentDescription("Response activity details").assertCountEquals(3)
        ui.onAllNodesWithContentDescription("Show tool details").assertCountEquals(0)
        ui.onNodeWithText("Retried answer.").assertIsDisplayed()
    }

    @Test fun responseErrorsStayVisibleEvenWhenFailedToolDetailsAreCollapsed() {
        state = state.copy(messages = listOf(assistant("failure",listOf(tool(1).copy(status = "error")))
            .copy(error = "Synthetic response failed. Please try again.")))
        conversation()
        ui.onNodeWithText("Thinking · Failed").assertIsDisplayed()
        ui.onNodeWithText("Synthetic response failed. Please try again.").assertIsDisplayed()
        ui.onNodeWithText("Run command · Failed").assertDoesNotExist()
        header().performClick()
        ui.onNodeWithText("Run command · Failed").assertIsDisplayed()
    }

    @Test fun toolOnlyActivityDoesNotInventAnIsolatedThinkingDuration() {
        state = state.copy(messages = listOf(assistant("no-reasoning",listOf(tool(1),ContentBlock("text","Answer without a reasoning summary.")))))
        conversation()
        ui.onNodeWithText("Thought for 0.2 seconds").assertIsDisplayed()
        header().performClick()
        ui.onNodeWithText("No reasoning summary was exposed by the provider.").assertIsDisplayed()
        ui.onNodeWithText("Response time · 0.2 seconds").assertIsDisplayed()
        ui.onAllNodesWithText("Reported reasoning time",substring = true).assertCountEquals(0)
        ui.onNodeWithText("Response wall time includes generation and tools; it is not isolated thinking time.").assertIsDisplayed()
    }

    @Test fun searchJumpsToTheAnswerWithoutCountingHiddenToolOnlyRows() {
        val target = "Search target after the grouped tool steps."
        state = state.copy(messages = listOf(user("search-user","Find an earlier answer")) +
            (1..8).map { assistant("search-tool-$it",listOf(tool(it))) } +
            assistant("search-target",listOf(ContentBlock("text",target))) +
            (1..24).flatMap { listOf(user("later-user-$it","Later question $it"),
                assistant("later-answer-$it",listOf(ContentBlock("text","Later answer $it. ".repeat(12))))) })
        var query by mutableStateOf("")
        ui.setContent { LatticeTheme("Light","Default") { Conversation(state,16.dp,16.dp,query,{},{},{},{}) } }
        ui.waitForIdle()
        ui.runOnIdle { query = target }
        ui.waitForIdle()
        ui.onNodeWithText(target).assertIsDisplayed()
        ui.onNodeWithText("1 matching message").assertIsDisplayed()
    }
}
