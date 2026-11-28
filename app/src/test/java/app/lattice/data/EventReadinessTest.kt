package app.lattice.data

import kotlinx.coroutines.async
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class EventReadinessTest {
    @Test fun waiterFollowsReplacementSubscription() = runTest {
        val readiness = EventReadiness(); val old = readiness.reset()
        val waiter = async { readiness.awaitReady() }; runCurrent()
        val replacement = readiness.reset(); readiness.connected(old); runCurrent()
        assertFalse(waiter.isCompleted)
        readiness.connected(replacement); assertEquals(replacement,waiter.await())
    }
    @Test fun disconnectInvalidatesAlreadyReadyTicketImmediately() = runTest {
        val readiness = EventReadiness(); val ticket = readiness.reset(); readiness.connected(ticket)
        assertEquals(ticket,readiness.awaitReady()); assertTrue(readiness.isReady(ticket))
        val next = readiness.reset(); assertFalse(readiness.isReady(ticket)); assertFalse(readiness.isReady(next))
        readiness.connected(next); assertTrue(readiness.isReady(next)); assertFalse(readiness.isReady(ticket))
    }
}
