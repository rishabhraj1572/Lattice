package app.lattice.data

import kotlinx.serialization.json.*

/** Pure reducer. Terminal payloads replace deltas; local receipt timestamps are never persisted. */
object LiveMessages {
    fun reduce(original: List<ChatMessage>, events: List<JsonObject>, sessionId: String): List<ChatMessage> {
        val messages = original.toMutableList()
        for(event in events) {
            val type = event["type"].s(); val d = (event["data"] ?: event["properties"]).o()
            if(d["sessionID"].s() != sessionId) continue
            val mid = d["assistantMessageID"].s(d["messageID"].s())
            if(mid.isBlank()) continue
            var index = messages.indexOfFirst { it.id == mid }
            if(index < 0) { messages += ChatMessage(mid,"assistant",emptyList(),d["started"].n().takeIf { it > 0 } ?: event["created"].n()); index = messages.lastIndex }
            val message = messages[index].copy(receivedAtNanos = event["_receivedNanos"].n().takeIf { it > 0 } ?: messages[index].receivedAtNanos)
            val blocks = message.blocks.toMutableList(); val timestamp = event["created"].n()
            when {
                type == "session.message.content.updated" -> {
                    messages[index] = message.copy(blocks = d["content"].a().mapNotNull(Wire::block).mapIndexed { ordinal,b ->
                        val previous = blocks.getOrNull(ordinal)?.takeIf { it.type == b.type }
                        if(b.type in listOf("text","reasoning") && b.completedAt == 0L) {
                            if(previous?.status == "completed") b.copy(status = "completed",startedAt = previous.startedAt,completedAt = previous.completedAt)
                            else b.copy(resyncing = true)
                        } else b
                    }); continue
                }
                type == "session.step.ended" || type == "session.step.failed" -> {
                    messages[index] = message.copy(completedAt = timestamp,error = d["error"].o()["message"].s(message.error)); continue
                }
                type.startsWith("session.text.") || type.startsWith("session.reasoning.") -> {
                    val ordinal = (d["ordinal"] as? JsonPrimitive)?.intOrNull ?: continue
                    if(ordinal !in 0..4095) continue
                    while(blocks.size <= ordinal) blocks += ContentBlock("pending")
                    val kind = if(type.startsWith("session.text.")) "text" else "reasoning"
                    val old = blocks[ordinal].takeIf { it.type == kind } ?: ContentBlock(kind)
                    blocks[ordinal] = when {
                        type.endsWith(".started") -> if(old.status == "completed") old else old.copy(status = "running",startedAt = old.startedAt.takeIf { it > 0 } ?: timestamp)
                        type.endsWith(".ended") -> old.copy(text = d["text"].s(),status = "completed",completedAt = timestamp,resyncing = false)
                        type.endsWith(".delta") && !old.resyncing && old.status != "completed" && message.completedAt == 0L -> old.copy(text = old.text + d["delta"].s(),status = "running")
                        else -> old
                    }
                }
                type.startsWith("session.tool.") -> {
                    val id = d["id"].s(); if(id.isBlank()) continue
                    var slot = blocks.indexOfFirst { it.id == id }
                    if(slot < 0) { blocks += ContentBlock("tool",id = id,name = d["name"].s()); slot = blocks.lastIndex }
                    val old = blocks[slot]; val terminal = old.status in listOf("completed","error","cancelled")
                    blocks[slot] = when(type) {
                        "session.tool.input.started" -> if(terminal) old else old.copy(name = d["name"].s(old.name),status = "streaming")
                        "session.tool.input.delta" -> if(terminal || old.resyncing) old else old.copy(input = old.input + d["delta"].s())
                        "session.tool.input.ended" -> if(terminal) old else old.copy(input = d["text"].s(),resyncing = false)
                        "session.tool.called" -> if(terminal) old else old.copy(status = "running",input = d["input"]?.toString().orEmpty(),startedAt = timestamp,resyncing = false)
                        "session.tool.progress" -> if(terminal) old else old.copy(progress = d["metadata"].o()["title"].s(d["metadata"].o()["description"].s(old.progress)))
                        "session.tool.success", "session.tool.failed" -> old.copy(status = if(type.endsWith("success")) "completed" else "error",completedAt = timestamp,
                            output = d["content"].a().joinToString("\n") { it.o()["text"].s() }.ifBlank { d["error"].o()["message"].s() })
                        else -> old
                    }
                }
                else -> continue
            }
            messages[index] = message.copy(blocks = blocks)
        }
        return messages
    }
    /**
     * A snapshot has no event cursor. Preserve blocks already owned by this SSE subscription.
     * After opening/reconnecting mid-block, don't append ambiguous deltas to a partial snapshot:
     * keep it visible, then accept the authoritative ended/content payload (or final idle fetch).
     */
    fun reconcile(snapshot: List<ChatMessage>,live: List<ChatMessage>,preserve: Set<String>,active: Boolean): List<ChatMessage> {
        val byId = live.associateBy { it.id }
        val lastAssistant = snapshot.lastOrNull { it.role == "assistant" }?.id
        val merged = snapshot.map { message ->
            if(message.id in preserve && byId[message.id] != null) byId.getValue(message.id)
            else if(active && message.id == lastAssistant && message.completedAt == 0L) message.copy(blocks = message.blocks.map { b ->
                if(b.type in listOf("text","reasoning") && b.status != "completed" || b.type == "tool" && b.status == "streaming") b.copy(resyncing = true) else b
            }) else message
        }
        val known = snapshot.mapTo(mutableSetOf()) { it.id }
        return merged + live.filter { it.id in preserve && it.id !in known }
    }
    fun isContent(type: String) = type.startsWith("session.text.") || type.startsWith("session.reasoning.") ||
        type.startsWith("session.tool.") || type.startsWith("session.step.") || type == "session.message.content.updated"
}
