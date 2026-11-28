package app.lattice.data

import org.junit.Assert.*
import org.junit.Test

class PendingSendsTest {
    @Test fun staleCompletionCannotReleaseANewerOwner() {
        val pending = PendingSends()
        pending.claim("session","old")
        assertTrue(pending.release("session","old"))
        pending.claim("session","new")
        assertFalse(pending.release("session","old"))
        assertTrue("session" in pending); assertEquals("new",pending.tokenFor("session"))
    }
    @Test fun separateConversationsRetainIndependentOwners() {
        val pending = PendingSends()
        pending.claim("a","first"); pending.claim("b","second")
        assertTrue(pending.release("a","first"))
        assertEquals(setOf("b"),pending.sessions); assertEquals("second",pending.tokenFor("b"))
        assertFalse(null in pending)
    }
    @Test fun oldConnectionCompletionCannotReleaseTheNewConnectionOwner() {
        val pending = PendingSends()
        pending.claim("reused-server-id","old-connection"); pending.clear()
        pending.claim("reused-server-id","new-connection")
        assertFalse(pending.release("reused-server-id","old-connection"))
        assertEquals(setOf("reused-server-id"),pending.sessions)
    }
}
