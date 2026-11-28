package app.lattice.data

/** Tracks only opaque IDs. Notification decisions never need prompts, paths or message bodies. */
internal class TaskWatchLedger(ids: Set<String>) {
    enum class Kind { Approval, Finished, Failed, Interrupted, NoLongerRunning }
    data class Alert(val sessionId: String,val kind: Kind)
    private val watched = ids.toMutableSet()
    private val settled = mutableSetOf<String>()
    private val seenApprovals = mutableSetOf<String>()
    private val versions = ids.associateWith { 0L }.toMutableMap()
    private var revision = 0L
    val count: Int get() = watched.size
    fun checkpoint(): Map<String,Long> = versions.toMap()
    fun add(ids: Set<String>) {
        ids.filter { it.isNotBlank() && it !in settled && it !in watched }.forEach {
            watched.add(it); versions[it] = ++revision
        }
    }
    fun started(id: String) {
        if(id !in versions) return
        settled.remove(id); watched.add(id); versions[id] = ++revision
    }
    fun terminal(id: String,kind: Kind): Alert? {
        if(!watched.remove(id)) return null
        settled.add(id); versions[id] = ++revision
        return Alert(id,kind)
    }
    fun snapshot(active: Set<String>,approvals: List<Pair<String,String>>,before: Map<String,Long> = checkpoint()): List<Alert> {
        // Ignore entries changed by SSE or a newly added watch while HTTP was in flight.
        val unchanged = versions.keys.filter { versions[it] == before[it] }.toSet()
        val stillWorking = active + approvals.map { it.second }
        (settled intersect stillWorking intersect unchanged).forEach { started(it) }
        val alerts = (watched - stillWorking).filter { it in unchanged }.mapNotNull { terminal(it,Kind.NoLongerRunning) }.toMutableList()
        approvals.forEach { (requestId,sessionId) ->
            if(requestId.isNotBlank() && sessionId in watched && sessionId in unchanged && seenApprovals.add(requestId)) alerts += Alert(sessionId,Kind.Approval)
        }
        return alerts
    }
}
