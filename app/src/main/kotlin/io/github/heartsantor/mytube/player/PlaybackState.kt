package io.github.heartsantor.mytube.player

import androidx.compose.runtime.Immutable
import androidx.media3.common.TrackGroup
import io.github.heartsantor.mytube.data.remote.SkipSegment
import io.github.heartsantor.mytube.model.Chapter
import io.github.heartsantor.mytube.model.Video
import org.schabi.newpipe.extractor.stream.Frameset
import kotlin.math.abs

@Immutable
data class PlaybackState(
    val video: Video? = null,
    val details: VideoDetails? = null,
    val loading: Boolean = false,
    val error: PlaybackError? = null,

    val queue: List<Video> = emptyList(),
    val queueIndex: Int = 0,

    val tracks: TrackOptions = TrackOptions(),
    val segments: List<SkipSegment> = emptyList(),
    /** Waiting for the user to confirm the skip. */
    val offeredSkip: SkipSegment? = null,
    /** Just skipped, so it can still be undone. */
    val skipped: SkipSegment? = null,

    val sleepAtMs: Long? = null,
    val sleepAtEnd: Boolean = false,
    val audioOnly: Boolean = false,
) {
    val hasNext get() = queueIndex < queue.lastIndex
    val hasPrevious get() = queueIndex > 0
}

@Immutable
data class VideoDetails(
    val descriptionHtml: String,
    val likes: Long,
    val channelSubscribers: Long,
    val channelVerified: Boolean,
    val category: String,
    val chapters: List<Chapter>,
    val related: List<Video>,
    val frames: Frameset?,
    val portrait: Boolean,
    /** Only for streams that are running; afterwards the comments matter more. */
    val liveChat: String?,
)

enum class PlaybackError {
    NETWORK, AGE_RESTRICTED, PRIVATE, PAID, NOT_IN_COUNTRY, BOT_CHECK, UNAVAILABLE, UNSUPPORTED, UNKNOWN
}

@Immutable
data class TrackOptions(
    val qualities: List<QualityOption> = emptyList(),
    /** Null while ExoPlayer picks the quality by itself. */
    val selectedQuality: QualityOption? = null,
    val audio: List<AudioOption> = emptyList(),
    val subtitles: List<SubtitleOption> = emptyList(),
)

@Immutable
data class QualityOption(
    val group: TrackGroup,
    val index: Int,
    /** The "1080" in 1080p. */
    val lines: Int,
    val fps: Int,
    val hdr: Boolean,
    val codec: String,
    val bitrate: Int,
) {
    val label: String
        get() = buildString {
            append(lines).append('p')
            if (fps > 30) append(fps)
            if (hdr) append(" HDR")
        }
}

private val STANDARD_LINES = listOf(144, 240, 360, 480, 720, 1080, 1440, 2160, 4320)

/**
 * The number people know a size by. A widescreen film of 1920×804 is still "1080p", and a vertical
 * video is named after its shorter side.
 */
internal fun qualityLines(width: Int, height: Int): Int {
    val lines = maxOf(minOf(width, height), maxOf(width, height) * 9 / 16)
    return STANDARD_LINES.find { abs(it - lines) <= it / 20 } ?: lines
}

@Immutable
data class AudioOption(val group: TrackGroup, val label: String, val language: String?, val selected: Boolean)

@Immutable
data class SubtitleOption(val group: TrackGroup, val label: String, val language: String?, val selected: Boolean)
