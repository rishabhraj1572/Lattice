package app.lattice

import app.lattice.data.ChatMessage
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import java.util.ArrayDeque
import kotlin.math.ceil

/** Opt-in, bounded, memory-only timings. Clock, scheduling and timing-only sink are testable.
 * Draws are coalesced Compose draw submissions, not every received event or physical presentation.
 */
internal class InteractionTimingCollector(
    private val clock: () -> Long,private val reporting: CoroutineScope,private val emit: (JsonObject) -> Unit,
) {
    @Volatile var enabled = false
        set(value) { synchronized(this) { field = value; if(!value) clear() } }
    private data class Sample(val token: String,val number: Long,val start: Long,
        val marks: LinkedHashMap<String,Long> = linkedMapOf(),val draws: ArrayDeque<Double> = ArrayDeque(),
        var lastDraw: Long = 0,var drawCount: Long = 0,var reportedMarks: Int = -1,var reportedDraws: Long = -1)
    private data class Snapshot(val number: Long,val start: Long,val marks: Map<String,Long>,val draws: List<Double>,val drawCount: Long)
    private val samples = linkedMapOf<String,Sample>()
    private val sessions = linkedMapOf<String,String>()
    private val messages = linkedMapOf<String,String>()
    private val reports = mutableMapOf<String,Job>()
    private var sequence = 0L
    private var generation = 0L
    @Synchronized fun clear() {
        generation++
        reports.values.forEach { it.cancel() }; reports.clear()
        samples.clear(); sessions.clear(); messages.clear()
    }
    @Synchronized fun begin(token: String) {
        if(!enabled) return
        reports.remove(token)?.cancel()
        samples[token] = Sample(token,++sequence,clock())
        while(samples.size > 32) { val old = samples.keys.first(); samples.remove(old); reports.remove(old)?.cancel() }
        sessions.entries.removeAll { it.value !in samples }; messages.entries.removeAll { it.value !in samples }
    }
    @Synchronized fun mark(token: String,name: String,at: Long = clock()) {
        if(!enabled || name !in marks) return
        val sample = samples[token] ?: return
        if(at < sample.start || sample.marks.putIfAbsent(name,at) != null) return
        if(name in reportedMilestones) report(token)
    }
    @Synchronized fun bind(token: String,session: String) {
        if(!enabled || token !in samples || session.isBlank()) return
        sessions[session] = token
        while(sessions.size > 4096) sessions.remove(sessions.keys.first())
    }
    @Synchronized fun received(session: String,message: String,type: String,at: Long,hasText: Boolean) {
        if(!enabled) return
        val token = sessions[session] ?: return
        val submitted = samples[token]?.marks?.get("promptSubmission") ?: return
        // An event queued before this POST is not evidence of this send's backend latency.
        if(at < submitted) return
        mark(token,"firstEvent",at)
        if(message.isNotBlank()) messages[message] = token
        while(messages.size > 4096) messages.remove(messages.keys.first())
        if(type == "session.execution.started") mark(token,"firstBackendActivity",at)
        if(type.startsWith("session.reasoning.") || type.startsWith("session.tool.")) mark(token,"firstActivity",at)
        if(hasText) mark(token,"firstTextReceived",at)
        if(type == "session.idle" || type in terminalEvents) mark(token,"completion",at)
    }
    @Synchronized fun reconciled(session: String,terminal: Boolean) {
        if(!enabled) return
        val token = sessions[session] ?: return
        if(terminal && samples[token]?.marks?.containsKey("completion") == true) mark(token,"terminalReconciliation")
    }
    @Synchronized fun activityDrawn(session: String) {
        if(!enabled) return
        val token = sessions[session] ?: return
        mark(token,"processingIndicatorDraw")
    }
    @Synchronized fun drawn(message: ChatMessage) {
        if(!enabled) return
        val token = when(message.role) { "user" -> message.clientKey; "assistant" -> messages[message.id]; else -> null }
        val sample = samples[token] ?: return
        val at = clock()
        if(message.role == "user") mark(sample.token,"optimisticDraw",at)
        else {
            if(message.blocks.any { it.type == "reasoning" || it.type == "tool" }) mark(sample.token,"firstActivityDraw",at)
            if(message.blocks.any { it.type == "text" && it.text.isNotBlank() }) mark(sample.token,"firstTextDraw",at)
            val received = message.receivedAtNanos
            if(received >= sample.start && received > sample.lastDraw && received <= at) {
                if(sample.draws.size >= 4096) sample.draws.removeFirst()
                sample.draws.addLast((at - received) / 1e6); sample.lastDraw = received; sample.drawCount++
                // Throttled incremental reports also capture late terminal-correction draws.
                report(sample.token)
            }
        }
    }
    @Synchronized fun report(token: String) {
        val sample = samples[token] ?: return
        if(!enabled || reports[token]?.isActive == true) return
        val owner = generation
        val job = reporting.launch(start = CoroutineStart.LAZY) { delay(250); emitReport(token,owner,sample.number) }
        reports[token] = job; job.start()
    }
    private fun emitReport(token: String,owner: Long,number: Long) {
        val snapshot = synchronized(this) {
            if(!enabled || owner != generation || samples[token]?.number != number) return
            reports.remove(token)
            val sample = samples[token] ?: return
            if(sample.reportedMarks == sample.marks.size && sample.reportedDraws == sample.drawCount) return
            sample.reportedMarks = sample.marks.size; sample.reportedDraws = sample.drawCount
            Snapshot(sample.number,sample.start,sample.marks.toMap(),sample.draws.toList(),sample.drawCount)
        }
        // Sorting/JSON construction never hold the lock used by Compose's draw callback.
        val sorted = snapshot.draws.sorted()
        val row = buildJsonObject {
            put("sample",snapshot.number); put("clock","elapsedRealtimeNanos")
            put("drawMeaning","Compose draw submission, not physical presentation")
            put("drawCoverage","Observed coalesced message draws only; not every event or offscreen content")
            snapshot.marks.forEach { (key,value) -> put(key + "Ms",(value-snapshot.start)/1e6) }
            put("drawObservations",sorted.size); put("drawObservationsTotal",snapshot.drawCount)
            if(sorted.isNotEmpty()) put("receivedToDrawP95Ms",sorted[(ceil(sorted.size * .95).toInt()-1).coerceAtLeast(0)])
            intervals.forEach { (start,end) ->
                val a = snapshot.marks[start]; val b = snapshot.marks[end]
                if(a != null && b != null && b >= a) put("${start}To${end.replaceFirstChar { it.uppercase() }}Ms",(b-a)/1e6)
            }
        }
        synchronized(this) {
            // Disabling diagnostics or changing connections invalidates even an already-built report.
            if(enabled && generation == owner && samples[token]?.number == snapshot.number) emit(row)
        }
    }
    private companion object {
        val marks = setOf("feedbackState","optimisticDraw","sessionReady","policyVerified","streamReady","promptSubmission",
            "acknowledgment","firstEvent","firstBackendActivity","firstActivity","firstTextReceived","processingIndicatorDraw",
            "firstActivityDraw","firstTextDraw","completion","reconciliation","terminalReconciliation","failure")
        val reportedMilestones = setOf("firstActivityDraw","firstTextDraw","completion","reconciliation","terminalReconciliation","failure")
        val terminalEvents = setOf("session.execution.succeeded","session.execution.failed","session.execution.interrupted")
        val intervals = listOf("promptSubmission" to "acknowledgment","firstTextReceived" to "firstTextDraw","completion" to "terminalReconciliation")
    }
}
