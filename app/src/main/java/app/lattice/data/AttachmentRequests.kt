package app.lattice.data

/** A picker and its asynchronous read belong to one view and attachment revision.
 * No URI, file bytes, credentials or Android lifecycle objects are retained here.
 */
internal class AttachmentRequests {
    data class Owner(val connection: Int,val view: Int,val conversation: String)
    class Ticket internal constructor(val owner: Owner,val revision: Long)
    private var revision = 0L
    private var picker: Ticket? = null

    fun begin(owner: Owner): Boolean {
        if(picker != null) return false
        // A newer selection supersedes any older read that is still finishing.
        picker = Ticket(owner,++revision)
        return true
    }
    fun take(): Ticket? = picker.also { picker = null }
    /** Read-only disk restoration has the same invalidation boundary as a picker read. */
    fun snapshot(owner: Owner): Ticket = Ticket(owner,revision)
    /** Only a restored camera result may renew a lost process-local reservation. */
    fun resume(owner: Owner): Boolean = picker?.let { owns(it,owner) } ?: begin(owner)
    fun invalidate() { revision++ }
    fun owns(ticket: Ticket,owner: Owner): Boolean = ticket.revision == revision && ticket.owner == owner
}
