package io.github.heartsantor.mytube.data.remote

import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl

data class TranscriptCue(val startMs: Long, val text: String, val durationMs: Long = UNTIMED_MS)

/** For a cue that does not say how long it stays. */
private const val UNTIMED_MS = 3_000L

sealed interface TranscriptResult {
    class Cues(val cues: List<TranscriptCue>) : TranscriptResult

    /** YouTube is refusing at the moment, mostly for translations. Trying again at once does not help. */
    data object NotAvailableNow : TranscriptResult
}

/** The spoken text of a video comes from its subtitles; YouTube's own transcript needs an account. */
internal object Transcript {

    /** The subtitles at [address] as JSON, translated by YouTube when [translateTo] is a language such as "bn". */
    fun url(address: String, translateTo: String?): String = address.toHttpUrl().newBuilder()
        .setQueryParameter("fmt", "json3")
        .apply { if (translateTo != null) setQueryParameter("tlang", translateTo) else removeAllQueryParameters("tlang") }
        .build().toString()

    fun parse(body: String): List<TranscriptCue> = Json.parseToJsonElement(body).list("events").mapNotNull { event ->
        val text = event.list("segs").joinToString("") { it.string("utf8").orEmpty() }.replace('\n', ' ').trim()
        // Automatic subtitles have empty entries that only scroll the lines.
        if (text.isEmpty()) null else TranscriptCue(event.long("tStartMs") ?: 0, text, event.long("dDurationMs") ?: UNTIMED_MS)
    }
}
