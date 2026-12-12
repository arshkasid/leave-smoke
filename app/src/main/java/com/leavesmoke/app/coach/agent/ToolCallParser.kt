package com.leavesmoke.app.coach.agent

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

/** A tool request from the model: `{"tool":"name","args":{...}}`. */
data class ToolCall(val name: String, val args: JsonObject = JsonObject(emptyMap())) {
    fun string(key: String): String? = (args[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

    fun int(key: String): Int? {
        val p = args[key] as? JsonPrimitive ?: return null
        return p.intOrNull ?: p.doubleOrNull?.toInt() ?: p.contentOrNull?.trim()?.let { s ->
            Regex("-?\\d+").find(s)?.value?.toIntOrNull()
        }
    }

    /** Canonical compact form, used to echo the call back into the transcript. */
    fun toJson(): String = JsonObject(mapOf("tool" to JsonPrimitive(name), "args" to args)).toString()
}

/** Robust extraction of a tool call from free-form model output. Pure and unit tested. */
object ToolCallParser {
    private val json = Json { isLenient = true; ignoreUnknownKeys = true }
    private val fence = Regex("```[a-zA-Z]*")

    /** Returns the tool call if the text contains a JSON object with a "tool" (or "name") key. */
    fun parse(text: String): ToolCall? {
        val cleaned = stripFences(text)
        var start = cleaned.indexOf('{')
        while (start >= 0) {
            val candidate = extractObjectAt(cleaned, start)
            if (candidate != null) {
                toToolCall(candidate)?.let { return it }
            }
            start = cleaned.indexOf('{', start + 1)
        }
        return null
    }

    fun stripFences(text: String): String = text.replace(fence, " ").replace("`", " ")

    /** First balanced JSON object in [text], or null. */
    fun extractFirstJsonObject(text: String): String? {
        val cleaned = stripFences(text)
        var start = cleaned.indexOf('{')
        while (start >= 0) {
            extractObjectAt(cleaned, start)?.let { return it }
            start = cleaned.indexOf('{', start + 1)
        }
        return null
    }

    /** Balanced-brace scan from [start], aware of strings and escapes. */
    private fun extractObjectAt(text: String, start: Int): String? {
        var depth = 0
        var inString = false
        var quote = '"'
        var escaped = false
        for (i in start until text.length) {
            val c = text[i]
            if (inString) {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == quote -> inString = false
                }
                continue
            }
            when (c) {
                '"', '\'' -> { inString = true; quote = c }
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return text.substring(start, i + 1)
                }
            }
        }
        return null
    }

    private fun parseObject(raw: String): JsonObject? {
        // Small models sometimes use single quotes only.
        val normalized = if ('\'' in raw && '"' !in raw) raw.replace('\'', '"') else raw
        return runCatching { json.parseToJsonElement(normalized) }.getOrNull() as? JsonObject
    }

    private fun toToolCall(raw: String): ToolCall? {
        val obj = parseObject(raw) ?: return null
        val nameEl = obj["tool"] ?: obj["name"] ?: obj["function"] ?: obj["tool_name"]
        val name = (nameEl as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            ?: return null
        val args = argsOf(obj["args"] ?: obj["arguments"] ?: obj["parameters"] ?: obj["input"])
        return ToolCall(name.replace(' ', '_').replace('-', '_'), args)
    }

    private fun argsOf(el: JsonElement?): JsonObject = when (el) {
        is JsonObject -> el
        is JsonPrimitive -> el.contentOrNull?.let { s -> parseObject(s) } ?: JsonObject(emptyMap())
        else -> JsonObject(emptyMap())
    }
}
