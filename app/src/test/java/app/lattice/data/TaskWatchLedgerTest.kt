package app.lattice.data

import org.junit.Assert.*
import org.junit.Test

class TaskWatchLedgerTest {
    private val finished = TaskWatchLedger.Kind.Finished
    @Test fun onlyWatchedIdsCanProduceTerminalAlerts() {
        val ledger = TaskWatchLedger(setOf("a"))
        assertNull(ledger.terminal("unwatched",finished))
        assertEquals(TaskWatchLedger.Alert("a",finished),ledger.terminal("a",finished))
        assertEquals(0,ledger.count)
        assertNull(ledger.terminal("a",TaskWatchLedger.Kind.NoLongerRunning))
    }
    @Test fun snapshotsSayOnlyNoLongerRunningNotSuccessful() {
        val ledger = TaskWatchLedger(setOf("a","b"))
        assertEquals(listOf(TaskWatchLedger.Alert("a",TaskWatchLedger.Kind.NoLongerRunning)),ledger.snapshot(setOf("b"),emptyList()))
        assertEquals(1,ledger.count)
        assertTrue(ledger.snapshot(setOf("b"),emptyList()).isEmpty())
    }
    @Test fun approvalIsDeduplicatedAndDoesNotSettlePausedWork() {
        val ledger = TaskWatchLedger(setOf("a"))
        val approvals = listOf("request" to "a","foreign" to "b")
        assertEquals(listOf(TaskWatchLedger.Alert("a",TaskWatchLedger.Kind.Approval)),ledger.snapshot(emptySet(),approvals))
        assertEquals(1,ledger.count)
        assertTrue(ledger.snapshot(emptySet(),approvals).isEmpty())
    }
    @Test fun staleSnapshotCannotSettleAStartedRun() {
        val ledger = TaskWatchLedger(setOf("a")); val before = ledger.checkpoint()
        ledger.started("a")
        assertTrue(ledger.snapshot(emptySet(),emptyList(),before).isEmpty())
        assertEquals(1,ledger.count)
    }
    @Test fun staleSnapshotCannotResurrectCompletedRun() {
        val ledger = TaskWatchLedger(setOf("a","b")); val before = ledger.checkpoint()
        ledger.terminal("a",finished)
        assertTrue(ledger.snapshot(setOf("a","b"),emptyList(),before).isEmpty())
        assertEquals(1,ledger.count)
    }
    @Test fun newlyWatchedIdsAreNotSettledByEarlierSnapshot() {
        val ledger = TaskWatchLedger(setOf("a")); val before = ledger.checkpoint()
        ledger.add(setOf("a","b"))
        assertTrue(ledger.snapshot(setOf("a"),emptyList(),before).isEmpty())
        assertEquals(2,ledger.count)
    }
    @Test fun secondRunInSameConversationCanAlertAgain() {
        val ledger = TaskWatchLedger(setOf("a","b"))
        assertNotNull(ledger.terminal("a",finished))
        ledger.add(setOf("a")) // A delayed Activity intent is not proof of another run.
        assertEquals(1,ledger.count)
        ledger.started("a")
        assertEquals(2,ledger.count)
        assertNotNull(ledger.terminal("a",finished))
    }
    @Test fun authoritativeReconnectRestoresKnownSecondRun() {
        val ledger = TaskWatchLedger(setOf("a","b"))
        ledger.terminal("a",finished)
        assertTrue(ledger.snapshot(setOf("a","b"),emptyList()).isEmpty())
        assertEquals(2,ledger.count)
        assertNotNull(ledger.terminal("a",TaskWatchLedger.Kind.Failed))
    }
    @Test fun staleApprovalCannotDescribeNewerRun() {
        val ledger = TaskWatchLedger(setOf("a")); val before = ledger.checkpoint()
        ledger.started("a")
        assertTrue(ledger.snapshot(setOf("a"),listOf("old" to "a"),before).isEmpty())
        assertEquals(1,ledger.snapshot(setOf("a"),listOf("new" to "a")).size)
    }
    @Test fun emptyAndUnrelatedApprovalsDoNotAlert() {
        val ledger = TaskWatchLedger(setOf("a"))
        assertTrue(ledger.snapshot(setOf("a"),listOf("" to "a","request" to "b")).isEmpty())
        assertEquals(1,ledger.count)
    }
}
