package app.lattice

import app.lattice.data.ChatMessage
import app.lattice.data.ContentBlock
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class InteractionTimingCollectorTest {
    private var time = 1_000_000_000L
    private val rows = mutableListOf<JsonObject>()
    private fun TestScope.collector() = InteractionTimingCollector({ time },backgroundScope,rows::add)
    private fun InteractionTimingCollector.submitted(token: String = "private-token",session: String = "private-session") {
        begin(token); bind(token,session); time += 1_000_000; mark(token,"promptSubmission")
    }
    private fun TestScope.flush() { runCurrent(); advanceTimeBy(251); runCurrent() }
    private fun assistant(id: String = "private-message",received: Long = time) =
        ChatMessage(id,"assistant",listOf(ContentBlock("text","PRIVATE PROMPT / RESPONSE")),model = "private-model",receivedAtNanos = received)

    @Test fun disabledByDefaultAndDisablingCancelsPendingReports() = runTest {
        val metrics = collector(); metrics.submitted(); metrics.report("private-token"); flush()
        assertTrue(rows.isEmpty())
        metrics.enabled = true; metrics.submitted(); metrics.mark("private-token","failure")
        metrics.enabled = false; flush(); assertTrue(rows.isEmpty())
        metrics.enabled = true; metrics.report("private-token"); flush(); assertTrue(rows.isEmpty())
    }
    @Test fun connectionClearDropsAssociationsAndScheduledReportsEvenWhenSessionIdsRepeat() = runTest {
        val metrics = collector(); metrics.enabled = true; metrics.submitted(); metrics.report("private-token")
        metrics.clear()
        metrics.received("private-session","private-message","session.text.delta",time,true)
        metrics.drawn(assistant()); metrics.reconciled("private-session",true); flush()
        assertTrue(rows.isEmpty())
        metrics.submitted("new-token"); metrics.report("new-token"); flush()
        assertEquals(1,rows.size); assertFalse(rows.single().containsKey("firstTextReceivedMs"))
    }
    @Test fun queuedEventsBeforePromptSubmissionAreExcluded() = runTest {
        val metrics = collector(); metrics.enabled = true; metrics.begin("private-token"); metrics.bind("private-token","private-session")
        val queued = time; time += 5_000_000; metrics.mark("private-token","promptSubmission")
        metrics.received("private-session","private-message","session.text.delta",queued,true)
        metrics.drawn(assistant(received = queued)); metrics.report("private-token"); flush()
        assertFalse(rows.single().containsKey("firstEventMs")); assertFalse(rows.single().containsKey("firstTextDrawMs"))
    }
    @Test fun reportContainsOnlyWhitelistedTimingsNotContentOrIdentities() = runTest {
        val metrics = collector(); metrics.enabled = true; metrics.submitted()
        metrics.mark("private-token","https://private.example/secret")
        metrics.mark("private-token","acknowledgment"); metrics.received("private-session","private-message","session.text.delta",time,true)
        time += 4_000_000; metrics.drawn(assistant(received = time - 4_000_000)); flush()
        val encoded = rows.single().toString()
        listOf("PRIVATE","private-token","private-session","private-message","private-model","private.example").forEach { assertFalse(encoded.contains(it)) }
        assertEquals(4.0,rows.single().getValue("receivedToDrawP95Ms").jsonPrimitive.double,0.0)
        assertEquals(4.0,rows.single().getValue("firstTextReceivedToFirstTextDrawMs").jsonPrimitive.double,0.0)
    }
    @Test fun emptyContentIsNotFirstTextAndDrawRequiresExactAssociatedId() = runTest {
        val metrics = collector(); metrics.enabled = true; metrics.submitted()
        metrics.received("private-session","private-message","session.text.started",time,false)
        metrics.drawn(assistant("unrelated-id")); metrics.report("private-token"); flush()
        assertFalse(rows.single().containsKey("firstTextReceivedMs")); assertFalse(rows.single().containsKey("firstTextDrawMs"))
        time += 2_000_000; metrics.received("private-session","private-message","session.text.delta",time,true)
        metrics.drawn(assistant()); flush()
        assertTrue(rows.last().containsKey("firstTextReceivedMs")); assertTrue(rows.last().containsKey("firstTextDrawMs"))
    }
    @Test fun firstMilestonesAreStableAndTerminalReconciliationRequiresCompletion() = runTest {
        val metrics = collector(); metrics.enabled = true; metrics.submitted()
        metrics.reconciled("private-session",true); metrics.mark("private-token","acknowledgment")
        time += 6_000_000; metrics.mark("private-token","acknowledgment")
        metrics.received("private-session","","session.idle",time,false)
        time += 3_000_000; metrics.reconciled("private-session",true); flush()
        assertEquals(0.0,rows.single().getValue("promptSubmissionToAcknowledgmentMs").jsonPrimitive.double,0.0)
        assertEquals(3.0,rows.single().getValue("completionToTerminalReconciliationMs").jsonPrimitive.double,0.0)
    }
    @Test fun drawReportsAreThrottledDeduplicatedAndIncludeLateCorrection() = runTest {
        val metrics = collector(); metrics.enabled = true; metrics.submitted()
        metrics.received("private-session","private-message","session.text.delta",time,true)
        metrics.drawn(assistant()); repeat(20) { metrics.drawn(assistant()) }
        runCurrent(); advanceTimeBy(249); runCurrent(); assertTrue(rows.isEmpty())
        advanceTimeBy(2); runCurrent(); assertEquals(1,rows.size)
        assertEquals(1,rows.last().getValue("drawObservations").jsonPrimitive.int)
        time += 1_000_000; metrics.drawn(assistant()); flush()
        assertEquals(2,rows.size); assertEquals(2,rows.last().getValue("drawObservations").jsonPrimitive.int)
        metrics.report("private-token"); flush(); assertEquals(2,rows.size)
    }
    @Test fun sampleRetentionEvictsOldPendingReportAndAssociations() = runTest {
        val metrics = collector(); metrics.enabled = true
        repeat(33) { metrics.submitted("token-$it","session-$it"); metrics.report("token-$it") }
        metrics.received("session-0","old-message","session.text.delta",time,true)
        metrics.drawn(assistant("old-message")); flush()
        assertEquals(32,rows.size); assertFalse(rows.any { it.getValue("sample").jsonPrimitive.long == 1L })
    }
    @Test fun drawRingRemainsBoundedAndReportsNewSamplesAfterReachingCapacity() = runTest {
        val metrics = collector(); metrics.enabled = true; metrics.submitted()
        metrics.received("private-session","private-message","session.text.delta",time,true)
        repeat(4100) { time += 1_000_000; metrics.drawn(assistant()) }; flush()
        assertEquals(4096,rows.last().getValue("drawObservations").jsonPrimitive.int)
        assertEquals(4100,rows.last().getValue("drawObservationsTotal").jsonPrimitive.int)
        time += 1_000_000; metrics.drawn(assistant()); flush()
        assertEquals(4101,rows.last().getValue("drawObservationsTotal").jsonPrimitive.int)
    }
    @Test fun messageAssociationRetentionEvictsOnlyOldestExactIds() = runTest {
        val metrics = collector(); metrics.enabled = true; metrics.submitted()
        repeat(4097) { metrics.received("private-session","message-$it","session.text.delta",time,true) }
        metrics.drawn(assistant("message-0")); metrics.report("private-token"); flush()
        assertFalse(rows.last().containsKey("firstTextDrawMs"))
        metrics.drawn(assistant("message-4096")); flush(); assertTrue(rows.last().containsKey("firstTextDrawMs"))
    }
}
