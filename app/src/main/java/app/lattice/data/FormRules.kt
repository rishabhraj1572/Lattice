package app.lattice.data

import kotlinx.serialization.json.*

/** Client-side guidance only; the server remains the final answer validator. */
object FormRules {
    fun active(field: JsonObject, answers: Map<String, JsonElement>): Boolean = field["when"].a().all { raw ->
        val c = raw.o(); val equal = answers[c["key"].s()] == c["value"]
        if(c["op"].s() == "neq") !equal else equal
    }
    fun visible(field: JsonObject, answers: Map<String, JsonElement>) = !field["hidden"].b() && active(field,answers)
    fun valid(field: JsonObject, value: JsonElement?): Boolean {
        val type = field["type"].s()
        if(type !in setOf("string","boolean","number","integer","multiselect")) return false
        val empty = value == null || value == JsonNull || type == "string" && value.s().isEmpty() || type == "multiselect" && value.a().isEmpty()
        if(empty) return !field["required"].b()
        val p = value as? JsonPrimitive
        val options = field["options"].a().map { it.o()["value"].s() }
        return when(type) {
            "boolean" -> p?.booleanOrNull != null
            "number", "integer" -> {
                val number = p?.doubleOrNull ?: return false
                number.isFinite() && (type != "integer" || p.longOrNull != null) &&
                    number >= ((field["minimum"] as? JsonPrimitive)?.doubleOrNull ?: Double.NEGATIVE_INFINITY) &&
                    number <= ((field["maximum"] as? JsonPrimitive)?.doubleOrNull ?: Double.POSITIVE_INFINITY)
            }
            "string" -> p?.isString == true && value.s().length >= (field["minLength"]?.n() ?: 0) &&
                value.s().length <= (field["maxLength"]?.n() ?: Long.MAX_VALUE) && (options.isEmpty() || field["custom"].b() || value.s() in options)
            "multiselect" -> value is JsonArray && value.all { it is JsonPrimitive && it.isString } &&
                value.size >= (field["minItems"]?.n() ?: 0) && value.size <= (field["maxItems"]?.n() ?: Long.MAX_VALUE) &&
                value.distinct().size == value.size && (field["custom"].b() || value.all { it.s() in options })
            else -> false
        }
    }
}
