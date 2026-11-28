package app.lattice.data

/** Main-thread confined read tickets. A newer read or server invalidation revokes
 * an older response, even when live text has not changed. Tickets are never reused
 * across navigation/profile resets; bounded eviction also fails closed. */
class ReadOwnership(private val capacity: Int = 4096) {
    class Ticket internal constructor(val resource: String,internal val serial: Long)
    private var serial = 0L
    private val latest = linkedMapOf<String,Long>()
    init { require(capacity > 0) }
    fun begin(resource: String): Ticket {
        val ticket = Ticket(resource,++serial)
        latest.remove(resource); latest[resource] = ticket.serial
        if(latest.size > capacity) latest.remove(latest.keys.first())
        return ticket
    }
    fun owns(ticket: Ticket) = latest[ticket.resource] == ticket.serial
    fun invalidate(resource: String) { latest.remove(resource) }
    fun clear() { latest.clear() }
    companion object {
        const val approvals = "approvals"
        const val active = "active"
        const val history = "history"
        fun session(id: String) = "session:$id"
        fun messages(id: String) = "messages:$id"
        fun forms(id: String) = "forms:$id"
    }
}
