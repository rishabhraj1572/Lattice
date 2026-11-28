package app.lattice.data

import org.junit.Assert.*
import org.junit.Test

class MessageIdsTest {
    @Test fun matchesBundledOpenCodeTimestampLayout() {
        val id = MessageIdGenerator(clock = { 1795810837591L }).next()
        assertTrue(id.matches(Regex("msg_21eaac457001[0-9A-Za-z]{14}")))
    }
    @Test fun sameMillisecondCounterRemainsUniqueAndOrderedPast4095() {
        val generator = MessageIdGenerator(clock = { 1795810837591L })
        val ids = List(10_000) { generator.next() }
        assertEquals(ids.size,ids.toSet().size)
        assertEquals(ids,ids.sorted())
    }
    @Test fun clockRollbackDoesNotMoveIdsBackwards() {
        var now = 1795810837591L
        val generator = MessageIdGenerator(clock = { now })
        val first = generator.next(); now -= 60_000
        val second = generator.next(); now += 120_000
        val third = generator.next()
        assertTrue(first < second); assertTrue(second < third)
    }
    @Test fun concurrentCallsDoNotDuplicateCounterPrefixes() {
        val generator = MessageIdGenerator(clock = { 1795810837591L })
        val ids = java.util.Collections.synchronizedList(mutableListOf<String>())
        val threads = List(8) { Thread { repeat(1000) { ids += generator.next() } } }
        threads.forEach(Thread::start); threads.forEach(Thread::join)
        assertEquals(8000,ids.map { it.take(16) }.toSet().size)
    }
}
