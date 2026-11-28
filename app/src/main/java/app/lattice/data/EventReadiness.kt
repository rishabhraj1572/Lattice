package app.lattice.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/** Main-thread subscription generation. Reconnects wake waiters without reusing an old socket. */
class EventReadiness {
    private data class Subscription(val generation: Long = 0,val ready: Boolean = false)
    private val current = MutableStateFlow(Subscription())
    fun reset(): Long = (current.value.generation + 1).also { current.value = Subscription(it) }
    fun connected(generation: Long) {
        if(current.value.generation == generation) current.value = Subscription(generation,true)
    }
    suspend fun awaitReady(): Long = current.first { it.ready }.generation
    fun isReady(generation: Long): Boolean = current.value.let { it.ready && it.generation == generation }
    val ready get() = current.value.ready
}
