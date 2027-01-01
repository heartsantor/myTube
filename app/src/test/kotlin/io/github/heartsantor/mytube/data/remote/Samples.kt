package io.github.heartsantor.mytube.data.remote

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import java.time.Instant

/** Shortened answers of YouTube in src/test/resources. People who only wrote a comment have made-up names. */
internal object Samples {
    /** The moment that "1 day ago" and the like are counted from in the tests. */
    val now = at("2027-01-01T12:00:00Z")

    const val DAY = 24 * 60 * 60_000L

    fun at(time: String): Long = Instant.parse(time).toEpochMilli()

    fun text(name: String): String = javaClass.getResource("/$name")!!.readText()

    fun json(name: String): JsonElement = Json.parseToJsonElement(text(name))
}
