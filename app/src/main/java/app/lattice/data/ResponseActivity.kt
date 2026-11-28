package app.lattice.data

/** A projection only: keep message IDs, text ordering and provider tool/reasoning payloads intact. */
data class ResponseActivity(val ownerId: String,val messages: List<ChatMessage>) {
    val details get() = messages.flatMap { it.visibleBlocks }.filter { it.type == "reasoning" || it.type == "tool" }
    val reasoningMs: Long? get() {
        val reasoning = details.filter { it.type == "reasoning" }
        if(reasoning.isEmpty() || reasoning.any { it.durationMs == null }) return null
        return intervalUnion(reasoning.map { it.startedAt to it.completedAt })
    }
    // Response wall time is not inference time; the grouped row discloses the
    // fallback's meaning in its expanded timing details.
    val responseMs: Long? get() = if(messages.any { it.time <= 0 || it.completedAt < it.time }) null
        else intervalUnion(messages.map { it.time to it.completedAt })
    val failed get() = messages.any { it.error.isNotBlank() }
}

object ResponseActivities {
    /** One response between input boundaries. Explicit retry attempts start separate indicators. */
    fun project(messages: List<ChatMessage>): Map<String,ResponseActivity> {
        val groups = mutableListOf<MutableList<ChatMessage>>()
        var current: MutableList<ChatMessage>? = null
        var attempt = 0
        messages.filterNot { it.isConfiguration }.distinctBy { it.id }.forEach { message ->
            if(message.role != "assistant") { current = null; attempt = 0; return@forEach }
            if(current == null || message.retryAttempt > 0 && attempt != message.retryAttempt) {
                current = mutableListOf(); groups += current!!; attempt = message.retryAttempt
            }
            current!!.add(message)
        }
        return groups.associate { it.first().id to ResponseActivity(it.first().id,it.toList()) }
    }
}

/** Half-open server intervals; duplicates and overlap count once, gaps do not count. */
internal fun intervalUnion(intervals: List<Pair<Long,Long>>): Long {
    val valid = intervals.filter { it.first > 0 && it.second >= it.first }.sortedBy { it.first }
    if(valid.isEmpty()) return 0
    var start = valid.first().first; var end = valid.first().second; var total = 0L
    for((a,b) in valid.drop(1)) {
        if(a <= end) end = maxOf(end,b)
        else { total += end-start; start = a; end = b }
    }
    return total + end-start
}
