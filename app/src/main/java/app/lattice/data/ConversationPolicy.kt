package app.lattice.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

enum class ConversationMode { Chat, Work }

@Serializable data class ConversationPreferences(
    val mode: String = ConversationMode.Chat.name,
    val modelKey: String = "", val agent: String = "", val variant: String = "",
)

/** Session-scoped rules, never global/project configuration or a prompt pretending to be a sandbox. */
object ConversationPolicy {
    const val VERSION = 2
    fun rules(mode: ConversationMode, engine: Engine): JsonArray {
        val effect = if(mode == ConversationMode.Chat) "ask" else "allow"
        return JsonArray(listOf(if(engine == Engine.V2)
            obj("action" to "*".j(),"resource" to "*".j(),"effect" to effect.j())
        else obj("permission" to "*".j(),"pattern" to "*".j(),"action" to effect.j())))
    }
    fun metadata(existing: JsonObject, mode: ConversationMode): JsonObject = JsonObject(existing +
        ("lattice" to JsonObject(existing["lattice"].o() + mapOf("mode" to mode.name.j(),"policyVersion" to JsonPrimitive(VERSION)))))
    fun mode(raw: JsonObject): ConversationMode? = raw["metadata"].o()["lattice"].o()["mode"].s().let {
        value -> ConversationMode.entries.find { it.name == value }
    }
    fun verified(raw: JsonObject, mode: ConversationMode): Boolean {
        val version = raw["metadata"].o()["lattice"].o()["policyVersion"].n()
        val permissions = raw["permissions"] ?: raw["permission"] ?: return false
        val engine = if(raw["permissions"] != null) Engine.V2 else Engine.V1
        // V1 appends session updates; its last matching rule wins. A final universal rule
        // must cover every action/resource. V2 replaces the ruleset and is checked exactly.
        val expected = rules(mode,engine)
        val effective = if(engine == Engine.V1) permissions.a().lastOrNull() == expected.single() else permissions == expected
        return version == VERSION.toLong() && mode(raw) == mode && effective
    }
    fun supported(schema: JsonObject, engine: Engine): Boolean {
        val prefix = if(engine == Engine.V2) "/api" else ""
        val field = if(engine == Engine.V2) "permissions" else "permission"
        fun resolve(value: JsonElement?, depth: Int = 0): JsonObject {
            if(depth > 12) return obj()
            val node = value.o(); val ref = node["\$ref"].s()
            if(ref.isBlank()) return node
            if(!ref.startsWith("#/")) return obj()
            var target: JsonElement? = schema
            for(part in ref.removePrefix("#/").split('/')) target = target.o()[part.replace("~1","/").replace("~0","~")]
            return resolve(target,depth + 1)
        }
        fun properties(path: String,method: String): JsonObject {
            val body = resolve(schema["paths"].o()[path].o()[method].o()["requestBody"])
            val request = resolve(body["content"].o()["application/json"].o()["schema"])
            val fields = request["properties"].o().toMutableMap()
            request["allOf"].a().forEach { fields.putAll(resolve(it)["properties"].o()) }
            return JsonObject(fields)
        }
        return listOf(properties("$prefix/session","post"),properties("$prefix/session/{sessionID}","patch"))
            .all { field in it && "metadata" in it }
    }
}
