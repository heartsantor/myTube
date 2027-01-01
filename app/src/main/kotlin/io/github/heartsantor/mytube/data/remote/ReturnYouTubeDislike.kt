package io.github.heartsantor.mytube.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/** [dislikes] is an estimate made from the users of the service. */
data class Votes(val likes: Long, val dislikes: Long)

/**
 * Client for https://returnyoutubedislike.com, which guesses the dislikes that YouTube hides.
 *
 * The service learns which video is being watched, so it is only asked when the user has switched it on.
 */
class ReturnYouTubeDislike(private val client: OkHttpClient) {
    private val cache = recentlyUsed<String, Votes>(100)

    /** Null when nothing is known or the service does not answer. */
    suspend fun votes(videoId: String): Votes? = cache[videoId] ?: withContext(Dispatchers.IO) {
        try {
            client.newCall(Request.Builder().url("$API?videoId=$videoId").build()).execute().use { response ->
                if (response.isSuccessful) parse(response.body.string()) else null
            }
        } catch (_: IOException) {
            null
        } catch (_: SerializationException) {
            null
        }
    }?.also { cache[videoId] = it }

    companion object {
        private const val API = "https://returnyoutubedislikeapi.com/votes"

        internal fun parse(body: String): Votes? = Json.parseToJsonElement(body).let {
            Votes(it.long("likes") ?: return null, it.long("dislikes") ?: return null)
        }
    }
}
