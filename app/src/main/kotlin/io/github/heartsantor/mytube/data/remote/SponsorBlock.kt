package io.github.heartsantor.mytube.data.remote

import io.github.heartsantor.mytube.data.settings.SegmentCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.MessageDigest

data class SkipSegment(
    val id: String,
    val category: SegmentCategory,
    val startMs: Long,
    val endMs: Long,
)

/** What a video is as a whole. There is no part of it to skip then. */
enum class VideoLabel(val id: String) {
    SPONSOR("sponsor"),
    SELF_PROMO("selfpromo"),
    EXCLUSIVE_ACCESS("exclusive_access"),
}

/**
 * What viewers have marked in a video.
 *
 * @property highlightMs the one point most people have come for
 */
data class VideoMarks(val segments: List<SkipSegment> = emptyList(), val highlightMs: Long? = null, val label: VideoLabel? = null)

/**
 * Client for the community database at https://sponsor.ajay.app.
 *
 * Only the first five characters of the hashed video id are sent, so the server cannot tell which
 * video is being watched.
 */
class SponsorBlock(private val client: OkHttpClient) {

    suspend fun marks(videoId: String): VideoMarks = withContext(Dispatchers.IO) {
        val url = "$API/${hashPrefix(videoId, length = 5)}".toHttpUrl().newBuilder()
            .addQueryParameter("categories", list(SegmentCategory.entries.map { it.id } + HIGHLIGHT + VideoLabel.entries.map { it.id }))
            .addQueryParameter("actionTypes", list(listOf(SKIP, POINT, WHOLE_VIDEO)))
            .build()
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            // 404 is the normal answer when nobody has submitted anything.
            if (!response.isSuccessful) VideoMarks() else parse(response.body.string(), videoId)
        }
    }

    private fun list(names: List<String>) = names.distinct().joinToString(",", "[", "]") { "\"$it\"" }

    @Serializable
    private data class VideoDto(val videoID: String, val segments: List<SegmentDto>)

    @Serializable
    private data class SegmentDto(
        val UUID: String,
        val category: String,
        val segment: List<Double>,
        val actionType: String = SKIP,
        val votes: Int = 0,
    )

    companion object {
        private const val API = "https://sponsor.ajay.app/api/skipSegments"
        private const val HIGHLIGHT = "poi_highlight"
        private const val SKIP = "skip"
        private const val POINT = "poi"
        private const val WHOLE_VIDEO = "full"
        private val json = Json { ignoreUnknownKeys = true }

        /** @param length what each part of the service wants to have; anything else is refused or a waste of data */
        internal fun hashPrefix(videoId: String, length: Int): String =
            MessageDigest.getInstance("SHA-256").digest(videoId.toByteArray())
                .joinToString("") { "%02x".format(it) }.take(length)

        internal fun parse(body: String, videoId: String): VideoMarks {
            val found = json.decodeFromString<List<VideoDto>>(body)
                .filter { it.videoID == videoId }
                .flatMap { it.segments }
                .groupBy { it.actionType }
            val segments = found[SKIP].orEmpty()
                .mapNotNull { dto ->
                    val category = SegmentCategory.of(dto.category) ?: return@mapNotNull null
                    val (start, end) = dto.segment.takeIf { it.size == 2 } ?: return@mapNotNull null
                    SkipSegment(dto.UUID, category, (start * 1000).toLong(), (end * 1000).toLong())
                }
                .filter { it.endMs > it.startMs }
                .sortedBy { it.startMs }
            val highlight = found[POINT].orEmpty().filter { it.category == HIGHLIGHT }.maxByOrNull { it.votes }?.segment?.firstOrNull()
            val labels = found[WHOLE_VIDEO].orEmpty().sortedByDescending { it.votes }
            return VideoMarks(
                segments,
                highlightMs = highlight?.let { (it * 1000).toLong() },
                label = labels.firstNotNullOfOrNull { dto -> VideoLabel.entries.find { it.id == dto.category } },
            )
        }
    }
}
