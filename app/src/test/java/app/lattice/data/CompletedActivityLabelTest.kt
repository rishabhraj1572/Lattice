package app.lattice.data

import app.lattice.ui.responseActivityTitle
import org.junit.Assert.*
import org.junit.Test

class CompletedActivityLabelTest {
    private fun response(vararg blocks: ContentBlock,time: Long = 1_000,completed: Long = 13_000,error: String = "") =
        ResponseActivity("answer",listOf(ChatMessage("answer","assistant",blocks.toList(),time = time,completedAt = completed,error = error)))
    private fun title(activity: ResponseActivity,active: Boolean = false,chat: Boolean = true) = responseActivityTitle(activity,active,chat)

    @Test fun completedRowPrefersReportedReasoningOverWholeResponseTime() {
        val activity = response(ContentBlock("reasoning",startedAt = 2_000,completedAt = 5_000))
        assertEquals("Thought for 3 seconds",title(activity))
        assertEquals("Thinking…",title(activity,active = true))
        assertEquals("Reasoning activity · 3 seconds",title(activity,chat = false))
    }
    @Test fun toolOnlyResponseUsesCompleteServerResponseTime() {
        val activity = response(ContentBlock("tool",name = "shell",status = "completed",startedAt = 4_000,completedAt = 5_000))
        assertNull(activity.reasoningMs)
        assertEquals("Thought for 12 seconds",title(activity))
        assertEquals("Response activity · 12 seconds",title(activity,chat = false))
    }
    @Test fun incompleteReasoningFallsBackWithoutInventingInferenceTime() {
        assertEquals("Thought for 12 seconds",title(response(ContentBlock("reasoning",startedAt = 2_000))))
    }
    @Test fun missingOrInvalidTimestampsNeverInventZeroSeconds() {
        for(activity in listOf(response(time = 0),response(completed = 0),response(completed = 500))) {
            assertEquals("Thought · duration unavailable",title(activity))
        }
    }
    @Test fun completeZeroLengthProviderIntervalIsValid() {
        assertEquals("Thought for 0.0 seconds",title(response(ContentBlock("reasoning",startedAt = 2_000,completedAt = 2_000))))
    }
    @Test fun overlappingReasoningIntervalsCountOnceAndStayStableAcrossReload() {
        val activity = response(ContentBlock("reasoning",startedAt = 2_000,completedAt = 5_000),
            ContentBlock("reasoning",startedAt = 4_000,completedAt = 7_000))
        assertEquals("Thought for 5 seconds",title(activity))
        assertEquals(title(activity),title(activity.copy(messages = activity.messages.map { it.copy() })))
    }
    @Test fun failuresAndWorkLabelsRemainExplicit() {
        val activity = response(error = "Failed")
        assertEquals("Thinking · Failed",title(activity))
        assertEquals("Response activity · Failed",title(activity,chat = false))
        assertEquals("Processing…",title(activity,active = true,chat = false))
    }
}
