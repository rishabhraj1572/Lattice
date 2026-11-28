package app.lattice.data

import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

/** Installation-local metadata only. Never sent to the server or put in message/cache payloads. */
@Serializable data class DeviceReadEntry(
    val baseline: Long = 0,
    val updated: Long = 0,
    val observed: Boolean = false,
    val known: Map<String,String> = emptyMap(),
    val pending: Map<String,String> = emptyMap(),
)
@Serializable data class DeviceReadLedger(
    val baseline: Long? = null,
    val entries: Map<String,DeviceReadEntry> = emptyMap(),
) {
    val unread: Set<String> get() = entries.filterValues { it.pending.isNotEmpty() }.keys

    /** First sync/pagination quietly adopts old history; only later changes need message reads. */
    fun history(rows: List<ChatSession>): Pair<DeviceReadLedger,Set<String>> {
        val normal = rows.filterNot { it.temporary }
        val first = baseline == null
        val start = baseline ?: (normal.maxOfOrNull { it.updated } ?: 0)
        val seeded = entries.toMutableMap()
        val changed = mutableSetOf<String>()
        normal.forEach { row ->
            val old = seeded[row.id]
            if(old == null) {
                val cutoff = if(first || row.updated <= start) row.updated else start
                seeded[row.id] = DeviceReadEntry(baseline = cutoff,updated = cutoff)
                if(!first && row.updated > start) changed += row.id
            } else if(row.updated > old.updated) changed += row.id
        }
        return copy(baseline = start,entries = seeded) to changed
    }

    /** Only authoritative snapshots call this; stale/revoked HTTP reads must not enter the ledger. */
    fun observe(session: ChatSession,messages: List<ChatMessage>): DeviceReadLedger {
        if(session.temporary) return remove(session.id)
        val old = entries[session.id] ?: DeviceReadEntry(baseline = baseline ?: session.updated)
        val incoming = messages.filter(::isIncoming).associate { it.id to fingerprint(it) }
        val pending = old.pending.filter { (id,_) -> id in incoming }.toMutableMap()
        messages.filter(::isIncoming).forEach { message ->
            val hash = incoming.getValue(message.id)
            val previous = old.known[message.id]
            if(previous != hash && (old.observed || previous != null || maxOf(message.time,message.completedAt) > old.baseline)) pending[message.id] = hash
        }
        val entry = old.copy(updated = maxOf(old.updated,session.updated),observed = true,known = incoming,pending = pending)
        return copy(entries = entries + (session.id to entry))
    }

    /** A rendered snapshot clears only those exact versions, never a newer racing answer. */
    fun read(id: String,displayed: List<ChatMessage>): DeviceReadLedger {
        val old = entries[id] ?: return this
        if(old.pending.isEmpty()) return this
        val shown = displayed.filter(::isIncoming).associate { it.id to fingerprint(it) }
        val pending = old.pending.filterNot { (mid,hash) -> shown[mid] == hash }
        return if(pending == old.pending) this else copy(entries = entries + (id to old.copy(pending = pending)))
    }
    fun remove(id: String) = if(id in entries) copy(entries = entries - id) else this

    companion object {
        // Tools/reasoning, configuration rows and the user's own sends are not incoming replies.
        private fun isIncoming(message: ChatMessage) = message.id.isNotBlank() && message.role == "assistant" &&
            (message.text.isNotBlank() || message.error.isNotBlank() || message.files.isNotEmpty())
        private fun fingerprint(message: ChatMessage): String {
            val publicContent = buildJsonArray {
                add(message.text); add(message.error)
                message.files.forEach { file -> add(buildJsonArray { add(file.name); add(file.mime); add(file.uri) }) }
            }.toString()
            return MessageDigest.getInstance("SHA-256").digest(publicContent.toByteArray()).joinToString("") { "%02x".format(it) }
        }
    }
}
