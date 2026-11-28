package app.lattice.data

import org.junit.Assert.*
import org.junit.Test

class DeviceReadLedgerTest {
    private val session = ChatSession("a",updated = 100)
    private val old = ChatMessage("old","assistant",listOf(ContentBlock("text","Old answer")),time = 50,completedAt = 90)
    private val next = ChatMessage("next","assistant",listOf(ContentBlock("text","New answer")),time = 110,completedAt = 120)
    private fun baseline() = DeviceReadLedger().history(listOf(session)).first
    @Test fun initialHistoryAndOldPaginationAreQuietWithoutReadingEveryMessage() {
        val (ledger,changed) = DeviceReadLedger().history(listOf(session))
        assertTrue(changed.isEmpty()); assertTrue(ledger.unread.isEmpty())
        val (paged,more) = ledger.history(listOf(ChatSession("older",updated = 40)))
        assertTrue(more.isEmpty()); assertTrue(paged.observe(session,listOf(old)).unread.isEmpty())
    }
    @Test fun newAnswerIsUnreadUntilItsExactContentIsDisplayed() {
        val ledger = baseline().observe(session.copy(updated = 120),listOf(old,next))
        assertEquals(setOf("a"),ledger.unread)
        assertEquals(setOf("a"),ledger.read("a",listOf(old)).unread)
        assertTrue(ledger.read("a",listOf(old,next)).unread.isEmpty())
    }
    @Test fun replayCannotRelightReadAnswer() {
        val read = baseline().observe(session,listOf(old,next)).read("a",listOf(old,next))
        assertTrue(read.observe(session.copy(updated = 300),listOf(old,next)).unread.isEmpty())
    }
    @Test fun titleAndModelOnlyUpdatesNeverBecomeUnread() {
        val ledger = baseline().observe(session.copy(title = "Renamed",updated = 200,modelId = "other"),listOf(old))
        assertTrue(ledger.unread.isEmpty())
    }
    @Test fun userToolsReasoningAndConfigurationDoNotCountAsReplies() {
        val rows = listOf(next.copy(role = "user"),next.copy(id = "tool",blocks = listOf(ContentBlock("tool",output = "ok"))),
            next.copy(id = "reasoning",blocks = listOf(ContentBlock("reasoning","Summary"))),next.copy(role = "configuration"))
        assertTrue(baseline().observe(session,rows).unread.isEmpty())
    }
    @Test fun attachmentOnlyRepliesAndErrorsCount() {
        val file = next.copy(blocks = emptyList(),files = listOf(Attachment("report.pdf","application/pdf","https://example.invalid/file")))
        val error = next.copy(id = "error",blocks = emptyList(),error = "Response failed")
        assertEquals(setOf("a"),baseline().observe(session,listOf(file)).unread)
        assertEquals(setOf("a"),baseline().observe(session,listOf(error)).unread)
    }
    @Test fun sameIdEditCannotBeClearedByAnOlderRenderedSnapshot() {
        val changed = next.copy(blocks = listOf(ContentBlock("text","Corrected answer")))
        val ledger = baseline().observe(session,listOf(old,next)).read("a",listOf(old,next)).observe(session,listOf(old,changed))
        assertEquals(setOf("a"),ledger.read("a",listOf(old,next)).unread)
        assertTrue(ledger.read("a",listOf(old,changed)).unread.isEmpty())
    }
    @Test fun deletedUnreadReplyIsRemovedByAuthoritativeSnapshot() {
        assertTrue(baseline().observe(session,listOf(old,next)).observe(session,listOf(old)).unread.isEmpty())
    }
    @Test fun newRemoteConversationAfterBaselineGetsCheckedButOldOffPageOneDoesNot() {
        val (ledger,changed) = baseline().history(listOf(ChatSession("new",updated = 120),ChatSession("old-page",updated = 30)))
        assertEquals(setOf("new"),changed)
        assertEquals(setOf("new"),ledger.observe(ChatSession("new",updated = 120),listOf(next)).unread)
    }
    @Test fun persistenceRoundTripContainsNoTextFilesOrCredentials() {
        val ledger = baseline().observe(session,listOf(next))
        val encoded = wireJson.encodeToString(DeviceReadLedger.serializer(),ledger)
        assertFalse(encoded.contains("New answer")); assertEquals(ledger,wireJson.decodeFromString(DeviceReadLedger.serializer(),encoded))
    }
    @Test fun temporaryConversationsNeverEnterLedgerAndDeletionRemovesDot() {
        val ledger = baseline().observe(session,listOf(next))
        assertFalse(ledger.observe(session.copy(temporary = true),listOf(next)).entries.containsKey("a"))
        assertTrue(ledger.remove("a").unread.isEmpty())
    }
    @Test fun equalTimestampNewMessageAfterKnownSnapshotStillCountsThroughCompletionTime() {
        val ledger = baseline().observe(session,listOf(old)).observe(session,listOf(old,next.copy(time = 90)))
        assertEquals(setOf("a"),ledger.unread)
    }
    @Test fun newReplyAfterAnObservedEmptyConversationCountsEvenWithoutATimestamp() {
        val ledger = baseline().observe(session,emptyList()).observe(session,listOf(next.copy(time = 0,completedAt = 0)))
        assertEquals(setOf("a"),ledger.unread)
    }
    @Test fun equalTimestampNewReplyAfterKnownSnapshotCannotDisappear() {
        val ledger = baseline().observe(session,listOf(old)).observe(session,listOf(old,next.copy(time = 100,completedAt = 100)))
        assertEquals(setOf("a"),ledger.unread)
    }
}
