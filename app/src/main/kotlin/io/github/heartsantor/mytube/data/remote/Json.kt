package io.github.heartsantor.mytube.data.remote

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/*
 * Short ways into YouTube's deeply nested answers, which change without notice.
 * Anything that is missing or different gives null or an empty list, never an exception.
 */

/** Follows [path], for example "title.runs.0.text". A number picks an entry of a list, an empty path stays here. */
internal fun JsonElement?.at(path: String): JsonElement? =
    if (path.isEmpty()) this else path.split('.').fold(this) { element, step ->
        when (element) {
            is JsonObject -> element[step]
            is JsonArray -> step.toIntOrNull()?.let(element::getOrNull)
            else -> null
        }
    }

internal fun JsonElement?.list(path: String = ""): List<JsonElement> = (at(path) as? JsonArray).orEmpty()

internal fun JsonElement?.string(path: String = ""): String? = (at(path) as? JsonPrimitive)?.contentOrNull

internal fun JsonElement?.long(path: String): Long? = string(path)?.toDoubleOrNull()?.toLong()

internal fun JsonElement?.isTrue(path: String): Boolean = (at(path) as? JsonPrimitive)?.booleanOrNull == true

/** Everything stored under [key], however deep, in the order of the answer. */
internal fun JsonElement?.findAll(key: String): List<JsonElement> = buildList { collect(this@findAll, key) }

private fun MutableList<JsonElement>.collect(element: JsonElement?, key: String) {
    when (element) {
        is JsonObject -> element.forEach { (name, value) ->
            if (name == key) add(value)
            collect(value, key)
        }
        is JsonArray -> element.forEach { collect(it, key) }
        else -> Unit
    }
}

/** The first of [findAll]. */
internal fun JsonElement?.find(key: String): JsonElement? = when (this) {
    is JsonObject -> entries.firstNotNullOfOrNull { (name, value) -> if (name == key) value else value.find(key) }
    is JsonArray -> firstNotNullOfOrNull { it.find(key) }
    else -> null
}

/** A text comes as a plain string or in one of three wrappers. */
internal fun JsonElement?.text(path: String = ""): String? = when (val element = at(path)) {
    is JsonPrimitive -> element.contentOrNull
    is JsonObject -> element.string("simpleText")
        ?: element.string("content")
        ?: (element["runs"] as? JsonArray)?.joinToString("") { it.string("text").orEmpty() }
    else -> null
}?.takeIf(String::isNotBlank)

/** The sharpest picture up to [maxWidth] in a list of sizes: enough for a TV card, without the full-size file. */
internal fun JsonElement?.image(path: String = "", maxWidth: Int = 720): String? {
    val sizes = list(path).filter { it.string("url") != null }
    val best = sizes.filter { (it.long("width") ?: 0) in 1..maxWidth }.maxByOrNull { it.long("width") ?: 0 }
        ?: sizes.minByOrNull { it.long("width") ?: 0 }
    return best.string("url")?.let { if (it.startsWith("//")) "https:$it" else it }
}
