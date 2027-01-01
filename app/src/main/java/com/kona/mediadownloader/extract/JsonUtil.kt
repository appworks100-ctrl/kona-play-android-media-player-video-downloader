package com.kona.mediadownloader.extract

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

internal val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }

internal operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)
internal operator fun JsonElement?.get(index: Int): JsonElement? = (this as? JsonArray)?.getOrNull(index)
internal fun JsonElement?.at(vararg path: Any): JsonElement? {
    var cur: JsonElement? = this
    for (p in path) {
        cur = when (p) {
            is String -> cur[p]
            is Int -> cur[p]
            else -> null
        } ?: return null
    }
    return cur
}
internal val JsonElement?.str: String? get() = (this as? JsonPrimitive)?.contentOrNull
internal val JsonElement?.int: Int? get() = (this as? JsonPrimitive)?.let { it.intOrNull ?: it.contentOrNull?.toDoubleOrNull()?.toInt() }
internal val JsonElement?.long: Long? get() = (this as? JsonPrimitive)?.longOrNull
internal fun JsonElement?.list(): List<JsonElement> = (this as? JsonArray)?.toList() ?: emptyList()

/** Depth-first search for every value stored under [key] anywhere in the tree. */
internal fun JsonElement.findAll(key: String, out: MutableList<JsonElement> = mutableListOf()): List<JsonElement> {
    when (this) {
        is JsonObject -> forEach { (k, v) -> if (k == key) out.add(v); v.findAll(key, out) }
        is JsonArray -> forEach { it.findAll(key, out) }
        else -> Unit
    }
    return out
}

internal fun JsonElement.findFirstString(key: String): String? =
    findAll(key).firstNotNullOfOrNull { it.str?.takeIf { s -> s.isNotBlank() } }

/**
 * Reads JSON string values that appear as `"key":"value"` inside arbitrary text (e.g. a script body
 * that is not valid JSON on its own). Values are decoded with the real JSON string parser.
 */
internal object JsonScan {
    fun stringValues(text: String, key: String): List<String> {
        val needle = "\"$key\""
        val out = mutableListOf<String>()
        var from = 0
        while (true) {
            val k = text.indexOf(needle, from)
            if (k < 0) break
            var i = k + needle.length
            while (i < text.length && text[i].isWhitespace()) i++
            if (i < text.length && text[i] == ':') {
                i++
                while (i < text.length && text[i].isWhitespace()) i++
                if (i < text.length && text[i] == '"') {
                    val start = i
                    i++
                    while (i < text.length && text[i] != '"') { if (text[i] == '\\') i++; i++ }
                    if (i < text.length) {
                        runCatching { lenientJson.parseToJsonElement(text.substring(start, i + 1)).str }
                            .getOrNull()?.let(out::add)
                    }
                }
            }
            from = k + needle.length
        }
        return out
    }
}
