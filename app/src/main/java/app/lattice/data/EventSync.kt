package app.lattice.data

import kotlinx.serialization.json.*

/** Read invalidations, never a mutation/retry queue. Token events have no HTTP work. */
data class EventSyncPlan(
    val sessions: Set<String> = emptySet(),
    val messages: Set<Pair<String,String>> = emptySet(),
    val conversations: Set<String> = emptySet(),
    val forms: Set<String> = emptySet(),
    val approvals: Boolean = false,
    val active: Boolean = false,
    val history: Boolean = false,
) {
    operator fun plus(other: EventSyncPlan) = EventSyncPlan(sessions + other.sessions,messages + other.messages,
        conversations + other.conversations,forms + other.forms,approvals || other.approvals,active || other.active,history || other.history)
    val empty get() = this == EventSyncPlan()
}

object EventSync {
    fun data(event: JsonObject) = (event["data"] ?: event["properties"]).o()
    fun sessionId(event: JsonObject): String {
        val d = data(event)
        return d["sessionID"].s().ifBlank { d["form"].o()["sessionID"].s() }
            .ifBlank { d["info"].o()["sessionID"].s() }
            .ifBlank { d["part"].o()["sessionID"].s() }
            .ifBlank { if(event["type"].s() in setOf("session.created","session.updated","session.deleted")) d["info"].o()["id"].s() else "" }
    }
    fun plan(event: JsonObject): EventSyncPlan {
        val type = event["type"].s(); val d = data(event); val sid = sessionId(event)
        if(sid.isBlank()) return EventSyncPlan(approvals = type.startsWith("permission."))
        val mid = d["inboxID"].s().ifBlank { d["messageID"].s() }.ifBlank { d["info"].o()["id"].s() }
        return when {
            type.startsWith("permission.") -> EventSyncPlan(approvals = true)
            type.startsWith("form.") || type.startsWith("question.") -> EventSyncPlan(forms = setOf(sid))
            type == "session.inbox.delivered" || type == "message.updated" || type == "message.created" || type == "message.files.updated" ->
                EventSyncPlan(sessions = setOf(sid),messages = if(mid.isNotBlank()) setOf(sid to mid) else emptySet(),conversations = if(mid.isBlank()) setOf(sid) else emptySet())
            type == "session.idle" || type in setOf("session.execution.succeeded","session.execution.failed","session.execution.interrupted") ->
                EventSyncPlan(sessions = setOf(sid),conversations = setOf(sid),forms = setOf(sid),approvals = true)
            LiveMessages.isContent(type) -> EventSyncPlan()
            type in setOf("session.created","session.updated","session.deleted","session.renamed","session.archived","session.unarchived",
                "session.metadata.updated","session.permissions","session.moved","session.model.selected","session.agent.selected","session.execution.started","session.forked") -> EventSyncPlan(sessions = setOf(sid))
            type == "message.removed" || type.startsWith("message.part.") || type.startsWith("session.revert.") || type == "session.synthetic" || type.startsWith("session.shell.") -> EventSyncPlan(conversations = setOf(sid))
            else -> EventSyncPlan()
        }
    }
    /** Stable server IDs replace in place; next-draft/local feedback identity survives. */
    fun upsert(original: List<ChatMessage>,message: ChatMessage): List<ChatMessage> {
        if(message.id.isBlank() || message.isConfiguration) return original
        val old = original.find { it.id == message.id }
        val row = message.copy(clientKey = old?.clientKey.orEmpty(),receivedAtNanos = old?.receivedAtNanos ?: 0)
        return (original.filterNot { it.id == message.id } + row).sortedWith(compareBy<ChatMessage> { it.time }.thenBy { it.id })
    }
}

/** Bounded per-subscription ordering guard. Volatile events have no replay cursor.
 * A gap/reorder requires an authoritative read, not guessed/replayed deltas. */
class EventOrder {
    data class Decision(val accept: Boolean,val reconcile: Boolean = false)
    private val ids = LinkedHashSet<String>()
    private val sequences = linkedMapOf<String,Long>()
    private val clocks = linkedMapOf<String,Long>()
    fun reset(clearIds: Boolean = false) { sequences.clear(); clocks.clear(); if(clearIds) ids.clear() }
    fun accept(event: JsonObject): Decision {
        val id = event["id"].s()
        if(id.isNotBlank() && !ids.add(id)) return Decision(false)
        if(ids.size > 4096) ids.remove(ids.first())
        val durable = event["durable"].o(); val aggregate = durable["aggregateID"].s(); val seq = durable["seq"].n()
        var gap = false
        if(aggregate.isNotBlank() && seq > 0) {
            val previous = sequences[aggregate]
            if(previous != null && seq <= previous) return Decision(false,true)
            gap = previous != null && seq > previous + 1
            sequences[aggregate] = seq
            if(sequences.size > 4096) sequences.remove(sequences.keys.first())
        }
        val type = event["type"].s(); val d = EventSync.data(event); val time = event["created"].n()
        if(LiveMessages.isContent(type) && time > 0) {
            val lane = listOf(EventSync.sessionId(event),d["assistantMessageID"].s(d["messageID"].s()),
                if(type.startsWith("session.tool.")) "tool:${d["id"].s()}" else type.substringBeforeLast('.'),d["ordinal"].s()).joinToString("|")
            val previous = clocks[lane]
            if(previous != null && time < previous) return Decision(false,true)
            clocks[lane] = time
            if(clocks.size > 4096) clocks.remove(clocks.keys.first())
        }
        return Decision(true,gap)
    }
}
