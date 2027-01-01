package io.github.heartsantor.mytube.data.remote

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.OkHttpClient
import okhttp3.Request

/** A calmer title for a video. Null when the original is fine or nothing was suggested. */
data class Branding(val title: String?)

/**
 * Client for the community titles of https://dearrow.ajay.app.
 *
 * As with [SponsorBlock], only the start of the hashed video id is sent.
 */
class DeArrow(private val client: OkHttpClient, private val clock: () -> Long = System::currentTimeMillis) {
    private val cache = recentlyUsed<String, Branding>(500)

    /** A whole list of cards asks at once, which should not become a flood of requests. */
    private val dispatcher = Dispatchers.IO.limitedParallelism(4)

    /** When the service is down, not every card has to find that out again. */
    @Volatile
    private var silentUntil = 0L

    /** What is known without asking, null when nobody has asked yet. */
    fun known(videoId: String): Branding? = cache[videoId]

    /** Null when the service does not answer. */
    suspend fun branding(videoId: String): Branding? = cache[videoId] ?: withContext(dispatcher) {
        if (clock() < silentUntil) return@withContext null
        try {
            val url = "$API/${SponsorBlock.hashPrefix(videoId, length = 4)}"
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                when {
                    response.isSuccessful -> parse(response.body.string(), videoId)
                    response.code == 404 -> Branding(null)
                    else -> null
                }
            }
        } catch (_: IOException) {
            null
        } catch (_: SerializationException) {
            null
        }.also { if (it == null) silentUntil = clock() + SILENT_MS else cache[videoId] = it }
    }

    companion object {
        private const val API = "https://sponsor.ajay.app/api/branding"
        private const val SILENT_MS = 60_000L

        /** Marks words that must keep their capital letters. */
        private val MARK = Regex("""(^|\s)>(\S)""")

        internal fun parse(body: String, videoId: String): Branding {
            // The list is sorted, best one first. The original can win as well.
            val title = Json.parseToJsonElement(body).at(videoId).list("titles").firstOrNull()?.takeIf(::isTrusted)
            return Branding(title.string("title")?.replace(MARK, "$1$2")?.trim()?.ifEmpty { null })
        }

        private fun isTrusted(entry: JsonElement) =
            !entry.isTrue("original") && (entry.isTrue("locked") || (entry.long("votes") ?: -1) >= 0)
    }
}
