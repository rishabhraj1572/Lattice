package app.lattice.data

import kotlinx.serialization.Serializable

/** Recovery is a review ledger, never a retry queue. No content-based guessing of server IDs. */
@Serializable data class DeliveryRecord(
    val token: String, val sessionId: String, val text: String, val time: Long,
    val acknowledgedId: String = "", val hadFiles: Boolean = false,
    // Old ledgers conservatively default to possibly submitted. Never infer non-delivery.
    val submissionStarted: Boolean = true,
    // Known before POST when the server advertises client IDs. Not an acknowledgement.
    val requestedId: String = "",
    val replacementState: String = "",
    val files: List<Attachment> = emptyList(),
    val temporary: Boolean = false,
)

val DeliveryRecord.exactId get() = acknowledgedId.ifBlank { requestedId }

object OutgoingMessages {
    const val PREPARING = "Preparing…"
    const val SUBMITTING = "Sending…"
    const val CONFIRMING = "Submitted · syncing…"
    const val UNCERTAIN = "Delivery needs review"
    const val FAILED = "Not sent"

    fun local(token: String,text: String,files: List<Attachment>,time: Long) = ChatMessage(
        token,"user",listOf(ContentBlock("text",text)),time,files = files,clientKey = token,delivery = PREPARING)

    fun restore(record: DeliveryRecord) = local(record.token,record.text,record.files,record.time).copy(
        id = record.exactId.ifBlank { record.token },
        delivery = when { record.acknowledgedId.isNotBlank() -> CONFIRMING; record.submissionStarted -> UNCERTAIN; else -> FAILED })

    /** An early snapshot can arrive before the POST response. Only its exact acknowledgment
     * permits collapsing the two identities; identical text is deliberately irrelevant. */
    fun acknowledge(visible: List<ChatMessage>,token: String,id: String): List<ChatMessage> {
        require(id.isNotBlank())
        val local = visible.firstOrNull { it.clientKey == token } ?: return visible
        val authoritative = visible.firstOrNull { it.id == id && it.clientKey != token }
        val row = authoritative?.copy(clientKey = token) ?: local.copy(id = id,delivery = CONFIRMING)
        return visible.mapNotNull { message -> when {
            message.clientKey == token -> row
            message.id == id -> null
            else -> message
        } }
    }

    /** Preserve the row's Compose identity across the exact server acknowledgment and snapshots.
     * A snapshot without the acknowledged ID is not evidence that an uncertain send failed.
     * The previous visible predecessor orders a fresh optimistic row before early assistant SSE.
     */
    fun reconcile(authoritative: List<ChatMessage>,visible: List<ChatMessage>,awaitingAcknowledgment: Set<String> = emptySet()): List<ChatMessage> {
        // Until the POST supplies an exact ID, new server user rows cannot be distinguished
        // from this turn or another client's turn. Temporarily defer ALL previously unseen
        // user IDs while this in-flight request owns its guard; never guess by text/order/time.
        // An uncertain (no longer in-flight) ledger does not hide server history during review.
        val waiting = visible.any { it.clientKey in awaitingAcknowledgment && it.id == it.clientKey && it.delivery.isNotBlank() }
        val visibleUsers = if(waiting) visible.filter { it.role == "user" && (it.clientKey.isBlank() || it.id != it.clientKey) }.mapTo(mutableSetOf()) { it.id } else emptySet()
        val aliases = visible.filter { it.clientKey.isNotBlank() }.associateBy { it.id }
        val result = authoritative.filterNot { waiting && it.role == "user" && it.id !in visibleUsers }.map { message -> aliases[message.id]?.let {
            message.copy(clientKey = it.clientKey)
        } ?: message }.toMutableList()
        val known = result.mapTo(mutableSetOf()) { it.id }
        visible.forEachIndexed { index,message ->
            if(message.clientKey.isNotBlank() && message.delivery.isNotBlank() && known.add(message.id)) {
                val predecessor = visible.take(index).lastOrNull { it.id in known }?.id
                val position = predecessor?.let { id -> result.indexOfFirst { it.id == id } + 1 } ?: 0
                result.add(position.coerceIn(0,result.size),message)
            }
        }
        return result
    }
}
