package io.github.heartsantor.mytube.player

import androidx.compose.runtime.Immutable
import io.github.heartsantor.mytube.data.remote.SkipSegment
import io.github.heartsantor.mytube.data.remote.VideoMarks
import io.github.heartsantor.mytube.data.remote.WatchExtras
import io.github.heartsantor.mytube.model.Chapter
import io.github.heartsantor.mytube.model.Video
import org.schabi.newpipe.extractor.stream.Frameset

/** All times that end in "AtMs" belong to the system clock, all others to the video. */
@Immutable
data class PlaybackState(
    val video: Video? = null,
    /** Null until the page of the video has been loaded. */
    val details: VideoDetails? = null,
    /** The video plays, but its [details] could not be loaded. */
    val pageFailed: Boolean = false,
    val loading: Boolean = false,
    val error: PlaybackError? = null,
    /** With an [error] in a queue: when the next video starts unless the user calls `cancelSkip`. */
    val skipAtMs: Long? = null,
    /** With [PlaybackError.UPCOMING]: when the video starts, if that is known. Some are a little late. */
    val opensAtMs: Long? = null,
    /** The video is over and nothing else has started yet. */
    val ended: Boolean = false,
    /** The countdown to the next video. */
    val upNext: UpNext? = null,
    /** Paused because nobody has touched anything for hours. Playing on answers the question. */
    val stillWatching: Boolean = false,
    /** Paused until the user calls `dismissReminder`. */
    val reminder: Reminder? = null,

    val queue: List<Video> = emptyList(),
    val queueIndex: Int = 0,
    /** See [PlayQueue.byHand]. */
    val queueByHand: Boolean = false,
    val queueSource: OpenList? = null,

    val tracks: TrackOptions = TrackOptions(),
    /** Shown instead of the captions in [tracks]. */
    val translation: Translation? = null,
    val speed: Float = 1f,
    /** In half tones. */
    val pitch: Int = 0,
    val muted: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    /** The part that plays over and over. */
    val loop: LoopRange? = null,
    /** What viewers have marked. Empty while SponsorBlock is off, for everything or for this channel. */
    val marks: VideoMarks = VideoMarks(),
    /** Waiting for the user to confirm the skip. */
    val offeredSkip: SkipSegment? = null,
    /** Just skipped, so it can still be undone. */
    val skipped: SkipSegment? = null,

    val sleepAtMs: Long? = null,
    val sleepAtEnd: Boolean = false,
    val audioOnly: Boolean = false,
) {
    val hasNext get() = queueIndex < queue.lastIndex || (repeatMode == RepeatMode.ALL && queue.size > 1)
    val hasPrevious get() = queueIndex > 0
    val hasCaptionsOn get() = translation != null || tracks.subtitles.any { it.selected }
}

internal val PlaybackState.playQueue get() = PlayQueue(queue, queueIndex, queueByHand, queueSource)

internal fun PlaybackState.with(queue: PlayQueue) =
    copy(queue = queue.videos, queueIndex = queue.index, queueByHand = queue.byHand, queueSource = queue.source)

/** What stays when another video starts: the queue and everything that was not chosen for one video only. */
internal fun PlaybackState.startingWith(queue: PlayQueue) = PlaybackState(
    video = queue.current,
    queue = queue.videos,
    queueIndex = queue.index,
    queueByHand = queue.byHand,
    queueSource = queue.source,
    reminder = reminder,
    speed = speed,
    muted = muted,
    repeatMode = repeatMode,
    sleepAtMs = sleepAtMs,
    sleepAtEnd = sleepAtEnd,
    audioOnly = audioOnly,
)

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
    /** Empty when that part of the page could not be read; the video plays anyway. */
    val extras: WatchExtras = WatchExtras(),
)

enum class RepeatMode { OFF, ONE, ALL }

@Immutable
data class LoopRange(val startMs: Long, val endMs: Long)

enum class PlaybackError {
    NETWORK,
    AGE_RESTRICTED,
    PRIVATE,
    PAID,
    MEMBERS_ONLY,
    /** Videos made for kids do not play without an account. */
    KIDS,
    /** A live stream or premiere that has not started. */
    UPCOMING,
    NOT_IN_COUNTRY,
    BOT_CHECK,
    UNAVAILABLE,
    UNSUPPORTED,
    UNKNOWN,
}
