package io.github.heartsantor.mytube.data.feed

import io.github.heartsantor.mytube.data.remote.Topic
import io.github.heartsantor.mytube.model.Video
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** The beginning of the last feed, so that Home is filled at once when the app starts. */
@Serializable
data class StoredFeed(
    val builtAt: Long,
    /** The topics are not the same everywhere. */
    val country: String,
    val liked: List<Topic>,
    val videos: List<Video>,
    /** Null when nobody has scrolled down to them yet. */
    val shorts: List<Video>? = null,
)

/** Keeps the [StoredFeed] where the system may delete it when space is needed. */
class FeedFile(private val file: File) {
    /** One at a time, so that an older feed cannot overwrite a newer one. */
    private val dispatcher = Dispatchers.IO.limitedParallelism(1)

    suspend fun write(feed: StoredFeed) = withContext(dispatcher) {
        // A stream may be over when the file is read.
        val lasting = feed.copy(videos = feed.videos.filterNot(Video::isLive).take(MAX_VIDEOS))
        try {
            // The finished file takes the place of the old one, so there is never half a file.
            val draft = File(file.path + ".new")
            draft.writeText(json.encodeToString(lasting))
            draft.renameTo(file)
        } catch (_: IOException) {
            // Without space for it, the next start takes a moment longer.
        }
    }

    suspend fun read(): StoredFeed? = withContext(dispatcher) {
        try {
            json.decodeFromString<StoredFeed>(file.readText()).takeIf { it.videos.isNotEmpty() }
        } catch (_: IOException) {
            null
        } catch (_: SerializationException) {
            null
        }
    }

    companion object {
        const val MAX_VIDEOS = 40
        private val json = Json { ignoreUnknownKeys = true }
    }
}
