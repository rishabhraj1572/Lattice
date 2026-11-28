package app.lattice.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

val wireJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }
@Serializable data class TailReplacement(val sessionId: String,val messageId: String,val expectedLastId: String)
fun obj(vararg pairs: Pair<String, JsonElement?>) = JsonObject(pairs.filter { it.second != null }.associate { it.first to it.second!! })
fun String.j() = JsonPrimitive(this)
fun JsonElement?.o() = this as? JsonObject ?: JsonObject(emptyMap())
fun JsonElement?.a() = this as? JsonArray ?: JsonArray(emptyList())
fun JsonElement?.s(default: String = "") = (this as? JsonPrimitive)?.contentOrNull ?: default
fun JsonElement?.n() = (this as? JsonPrimitive)?.longOrNull ?: 0L
fun JsonElement?.b(default: Boolean = false) = (this as? JsonPrimitive)?.booleanOrNull ?: default
fun JsonElement.unwrap(): JsonElement = (this as? JsonObject)?.get("data") ?: this

@Serializable data class ServerProfile(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String = "My OpenCode", val url: String = "", val directory: String = "",
    val auth: String = "None", val username: String = "opencode", val secret: String = "",
    val allowLocalHttp: Boolean = false,
    val service: String = "OpenCode", val openworkUrl: String = "", val workspaceId: String = "",
) {
    override fun toString() = "ServerProfile(id=$id, service=$service, credentials=[redacted])"
}
enum class Engine { V1, V2 }
data class Connection(val engine: Engine, val version: String, val paths: Set<String>, val sessionPolicies: Boolean = false,
    val clientMessageIds: Boolean = false) {
    val prefix get() = if (engine == Engine.V2) "/api" else ""
    fun supports(path: String) = path in paths
}
@Serializable data class ChatSession(
    val id: String, val title: String = "New conversation", val directory: String = "",
    val parentId: String = "", val updated: Long = 0, val archived: Boolean = false,
    val modelId: String = "", val providerId: String = "", val agent: String = "", val variant: String = "",
    val mode: String = "", val policyVerified: Boolean = false,
    val temporary: Boolean = false,
    // V2 forks are not spawned children (parentID). Keep both relationships distinct.
    val forkSourceId: String = "",
)
@Serializable data class ModelChoice(val id: String, val providerId: String, val name: String, val variants: List<String> = emptyList(), val context: Long = 0) {
    val key get() = "$providerId/$id"
    fun ref(variant: String = "") = obj("id" to id.j(), "providerID" to providerId.j(), "variant" to variant.takeIf { it.isNotBlank() }?.j())
}
@Serializable data class AgentChoice(val id: String, val name: String, val description: String = "")
@Serializable data class Workspace(val id: String, val name: String, val directory: String, val apiUrl: String = "")
@Serializable data class Attachment(val name: String, val mime: String, val uri: String, val size: Int = 0,
    val serverFile: Boolean = false)
@Serializable data class ContentBlock(val type: String, val text: String = "", val id: String = "", val name: String = "", val status: String = "", val input: String = "", val output: String = "",
    val startedAt: Long = 0, val completedAt: Long = 0, val progress: String = "",
    @kotlinx.serialization.Transient val resyncing: Boolean = false) {
    val durationMs: Long? get() = if(startedAt > 0 && completedAt >= startedAt) completedAt - startedAt else null
}
@Serializable data class ChatMessage(val id: String, val role: String, val blocks: List<ContentBlock>, val time: Long = 0, val model: String = "", val error: String = "", val files: List<Attachment> = emptyList(), val completedAt: Long = 0,
    @kotlinx.serialization.Transient val clientKey: String = "", @kotlinx.serialization.Transient val delivery: String = "",
    @kotlinx.serialization.Transient val receivedAtNanos: Long = 0, val retryAttempt: Int = 0) {
    val visibleBlocks get() = if(role == "user") blocks else AssistantContent.blocks(blocks,completedAt == 0L)
    val text get() = visibleBlocks.filter { it.type == "text" && it.text.isNotEmpty() }.joinToString("\n\n") { it.text }
    val uiKey get() = clientKey.ifBlank { id }
    val isConfiguration get() = role in setOf("model-switched","agent-switched","location-switched","config-switched","configuration")
}
data class Approval(val id: String, val sessionId: String, val action: String, val resources: List<String>, val message: String)
data class PendingForm(val id: String, val sessionId: String, val title: String, val fields: JsonArray, val legacy: Boolean = false)
data class Discovery(val models: List<ModelChoice>, val agents: List<AgentChoice>, val workspaces: List<Workspace>, val commands: List<String>, val skills: List<String>)

object Wire {
    /** Read only provider/server exposed content. Never decode native reasoning payloads. */
    fun block(raw: JsonElement): ContentBlock? {
        val c = raw.o(); val type = c["type"].s(); val state = c["state"].o(); val time = c["time"].o()
        val start = time["ran"].n().takeIf { it > 0 } ?: time["start"].n().takeIf { it > 0 } ?: time["created"].n()
        val end = time["completed"].n().takeIf { it > 0 } ?: time["end"].n()
        return when(type) {
            "text", "reasoning" -> ContentBlock(type,c["text"].s(),id = c["id"].s(),
                status = if(end > 0) "completed" else "",startedAt = start,completedAt = end)
            "tool" -> ContentBlock(type,id = c["id"].s(c["callID"].s()),name = c["name"].s(c["tool"].s()),status = state["status"].s(),
                input = state["input"]?.let { if(it is JsonPrimitive) it.s() else it.toString() }.orEmpty(),
                output = state["output"].s().ifBlank { state["content"].a().joinToString("\n") { it.o()["text"].s() } }
                    .ifBlank { state["error"].s(state["error"].o()["message"].s()) },
                startedAt = start.takeIf { it > 0 } ?: state["time"].o()["start"].n(),
                completedAt = end.takeIf { it > 0 } ?: state["time"].o()["end"].n(),
                progress = state["metadata"].o()["title"].s(state["metadata"].o()["description"].s()))
            else -> null
        }
    }
    fun session(value: JsonElement): ChatSession {
        val x = value.unwrap().o(); val t = x["time"].o(); val m = x["model"].o()
        return ChatSession(x["id"].s(), x["title"].s().ifBlank { "New conversation" },
            x["location"].o()["directory"].s(x["directory"].s()), x["parentID"].s(), t["updated"].n(), t["archived"].n() > 0,
            m["id"].s(m["modelID"].s()), m["providerID"].s(), x["agent"].s(), m["variant"].s(),
            ConversationPolicy.mode(x)?.name.orEmpty(), ConversationPolicy.mode(x)?.let { ConversationPolicy.verified(x,it) } ?: false,
            x["metadata"].o()["latticeTemporary"].b(), x["fork"].o()["sessionID"].s())
    }
    fun message(value: JsonElement, engine: Engine): ChatMessage {
        val outer = value.o(); val x = if (engine == Engine.V1) outer["info"].o() else outer
        val role = if (engine == Engine.V1) x["role"].s() else x["type"].s()
        val rawBlocks = if (engine == Engine.V1) outer["parts"].a() else x["content"].a()
        val blocks = rawBlocks.mapNotNull(::block).toMutableList()
        if (engine == Engine.V2 && role in listOf("user", "synthetic", "system", "skill")) blocks += ContentBlock("text", x["text"].s())
        if (role == "shell") blocks += ContentBlock("tool", name = "Shell", output = x["output"].s(), input = x["command"].s())
        val rawFiles = (if (engine == Engine.V1) rawBlocks.filter { it.o()["type"].s() == "file" } else x["files"].a()) +
            rawBlocks.filter { it.o()["type"].s() == "tool" }.flatMap { tool ->
                val state = tool.o()["state"].o()
                state["content"].a().filter { it.o()["type"].s() == "file" } + state["attachments"].a()
            }
        val files = rawFiles.map {
            val f = it.o(); val mime = f["mime"].s()
            // source.uri is the original PC path, not necessarily retrievable. The
            // inline bytes are authoritative when the server includes both.
            val uri = f["data"].s().takeIf { it.isNotBlank() }?.let { data -> if(data.startsWith("data:")) data else "data:$mime;base64,$data" }
                ?: f["uri"].s().ifBlank { f["url"].s() }.ifBlank { f["source"].o()["uri"].s() }
            Attachment(f["name"].s(f["filename"].s("Attachment")), mime, uri,serverFile = true)
        }.filter { it.uri.isNotBlank() }.distinctBy { it.uri }
        val model = x["model"].o()["id"].s(x["modelID"].s())
        val err = x["error"]?.let { it.o()["message"].s(it.o()["data"].o()["message"].s("The server reported an execution error.")) } ?: ""
        return ChatMessage(x["id"].s(), role, blocks, x["time"].o()["created"].n(), model, err, files,x["time"].o()["completed"].n(),retryAttempt = x["retry"].o()["attempt"].n().toInt())
    }
    fun models(value: JsonElement, engine: Engine): List<ModelChoice> = if (engine == Engine.V2) {
        value.unwrap().a().filter { it.o()["enabled"].b(true) }.map { raw -> val m = raw.o(); ModelChoice(m["id"].s(), m["providerID"].s(), m["name"].s(m["id"].s()), m["variants"].a().map { it.o()["id"].s() }, m["limit"].o()["context"].n()) }
    } else {
        val connected = value.o()["connected"].a().map { it.s() }.toSet()
        value.o()["all"].a().filter { it.o()["id"].s() in connected }.flatMap { raw ->
            val p = raw.o(); p["models"].o().values.map { m0 -> val m = m0.o(); ModelChoice(m["id"].s(), p["id"].s(), m["name"].s(m["id"].s()), m["variants"].o().keys.toList(), m["limit"].o()["context"].n()) }
        }
    }
}
