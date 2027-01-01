package io.github.heartsantor.mytube.player

import androidx.compose.runtime.Immutable
import io.github.heartsantor.mytube.model.Video

/** The next video while the countdown to it runs. [startsAtMs] is a time of the system clock. */
@Immutable
data class UpNext(val video: Video, val startsAtMs: Long)

internal enum class AfterEnd { STOP, PLAY_NEXT, COUNT_DOWN }

/**
 * What happens when a video is over. Somebody who chose a list wants to see it without waiting, and nobody
 * can answer a countdown while the app is in the background.
 *
 * @param paused somebody has stopped, or moved to the end to look at it
 * @param inQueue the next video is part of the queue
 * @param suggestion there is a related video to go on with
 */
internal fun afterEnd(
    paused: Boolean,
    sleepAtEnd: Boolean,
    inQueue: Boolean,
    suggestion: Boolean,
    autoplay: Boolean,
    visible: Boolean,
): AfterEnd = when {
    paused || sleepAtEnd -> AfterEnd.STOP
    inQueue -> AfterEnd.PLAY_NEXT
    !suggestion || !autoplay -> AfterEnd.STOP
    visible -> AfterEnd.COUNT_DOWN
    else -> AfterEnd.PLAY_NEXT
}

/**
 * The related video to go on with: one that is new to the user, or else one that has not played in this
 * session. Music is often watched again, and must not stop because everything is known.
 */
internal fun suggestion(related: List<Video>, played: Set<String>, watched: Set<String>, allowed: (Video) -> Boolean): Video? {
    val fitting = related.filter { it.id !in played && !it.isLive && !it.isShort && allowed(it) }
    return fitting.firstOrNull { it.id !in watched } ?: fitting.firstOrNull()
}
