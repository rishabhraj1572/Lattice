package app.lattice

import android.os.SystemClock
import android.util.Log
import app.lattice.data.ChatMessage
import kotlinx.coroutines.*

/** Android clock/log boundary. The collector never retains message content or serializes identities. */
object InteractionMetrics {
    private val collector = InteractionTimingCollector(::now,CoroutineScope(SupervisorJob() + Dispatchers.Default)) {
        Log.i("LatticeTiming",it.toString())
    }
    var enabled: Boolean
        get() = collector.enabled
        set(value) { collector.enabled = value }
    fun now(): Long = SystemClock.elapsedRealtimeNanos()
    fun clear() = collector.clear()
    fun begin(token: String) = collector.begin(token)
    fun mark(token: String,name: String,at: Long = now()) = collector.mark(token,name,at)
    fun bind(token: String,session: String) = collector.bind(token,session)
    fun received(session: String,message: String,type: String,at: Long,hasText: Boolean) = collector.received(session,message,type,at,hasText)
    fun reconciled(session: String,terminal: Boolean) = collector.reconciled(session,terminal)
    fun activityDrawn(session: String) = collector.activityDrawn(session)
    fun drawn(message: ChatMessage) = collector.drawn(message)
    fun report(token: String) = collector.report(token)
}
