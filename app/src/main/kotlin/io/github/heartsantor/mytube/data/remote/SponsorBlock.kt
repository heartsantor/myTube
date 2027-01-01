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

/**
 * Client for the community database at https://sponsor.ajay.app.
 *
 * Only the first four characters of the hashed video id are sent, so the server cannot tell which
 * video is being watched.
 */
class SponsorBlock(private val client: OkHttpClient) {

    suspend fun segments(videoId: String): List<SkipSegment> = withContext(Dispatchers.IO) {
        val url = "$API/${hashPrefix(videoId)}".toHttpUrl().newBuilder()
            .addQueryParameter("categories", SegmentCategory.entries.joinToString(",", "[", "]") { "\"${it.id}\"" })
            .addQueryParameter("actionTypes", "[\"skip\"]")
            .build()
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            // 404 is the normal answer when nobody has submitted anything.
            if (!response.isSuccessful) emptyList() else parse(response.body.string(), videoId)
        }
    }

    @Serializable
    private data class VideoDto(val videoID: String, val segments: List<SegmentDto>)

    @Serializable
    private data class SegmentDto(val UUID: String, val category: String, val segment: List<Double>)

    companion object {
        private const val API = "https://sponsor.ajay.app/api/skipSegments"
        private val json = Json { ignoreUnknownKeys = true }

        internal fun hashPrefix(videoId: String): String =
            MessageDigest.getInstance("SHA-256").digest(videoId.toByteArray())
                .take(2).joinToString("") { "%02x".format(it) }

        internal fun parse(body: String, videoId: String): List<SkipSegment> =
            json.decodeFromString<List<VideoDto>>(body)
                .filter { it.videoID == videoId }
                .flatMap { it.segments }
                .mapNotNull { dto ->
                    val category = SegmentCategory.of(dto.category) ?: return@mapNotNull null
                    val (start, end) = dto.segment.takeIf { it.size == 2 } ?: return@mapNotNull null
                    SkipSegment(dto.UUID, category, (start * 1000).toLong(), (end * 1000).toLong())
                }
                .filter { it.endMs > it.startMs }
                .sortedBy { it.startMs }
    }
}
