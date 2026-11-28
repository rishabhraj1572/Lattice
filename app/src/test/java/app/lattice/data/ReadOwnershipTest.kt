package app.lattice.data

import org.junit.Assert.*
import org.junit.Test

class ReadOwnershipTest {
    @Test fun newerReadWinsEvenWhenResponsesCompleteInReverseOrder() {
        val reads = ReadOwnership(); val key = ReadOwnership.messages("s")
        val old = reads.begin(key); val new = reads.begin(key)
        assertTrue(reads.owns(new)); assertFalse(reads.owns(old))
    }
    @Test fun structuralEventRevokesOldSnapshotWithoutAnyTokenChange() {
        val reads = ReadOwnership(); val key = ReadOwnership.messages("s")
        val old = reads.begin(key); reads.invalidate(key)
        assertFalse(reads.owns(old)); assertTrue(reads.owns(reads.begin(key)))
    }
    @Test fun resourcesAndConversationsAreIndependent() {
        val reads = ReadOwnership()
        val message = reads.begin(ReadOwnership.messages("a")); val other = reads.begin(ReadOwnership.messages("b"))
        val forms = reads.begin(ReadOwnership.forms("a")); val detail = reads.begin(ReadOwnership.session("a"))
        reads.invalidate(ReadOwnership.forms("a"))
        assertTrue(reads.owns(message)); assertTrue(reads.owns(other)); assertTrue(reads.owns(detail)); assertFalse(reads.owns(forms))
    }
    @Test fun profileResetAndBoundedEvictionNeverReuseTicketIdentity() {
        val reads = ReadOwnership(2); val old = reads.begin("a")
        reads.clear(); val current = reads.begin("a")
        assertFalse(reads.owns(old)); assertTrue(reads.owns(current))
        reads.begin("b"); reads.begin("c")
        assertFalse(reads.owns(current)); assertFalse(reads.owns(old))
    }
}
