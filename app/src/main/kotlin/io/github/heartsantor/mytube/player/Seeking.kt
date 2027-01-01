package io.github.heartsantor.mytube.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** Moving within the current video: jumps, the seek bar, a part that repeats, and the live end of a stream. */
@OptIn(UnstableApi::class)
internal class Seeking(private val player: ExoPlayer, private val state: MutableStateFlow<PlaybackState>) {
    private var scrubbedFrom: Long? = null

    val isScrubbing get() = scrubbedFrom != null

    fun by(deltaMs: Long) {
        val end = player.duration.takeIf { it != C.TIME_UNSET } ?: Long.MAX_VALUE
        player.seekTo((player.currentPosition + deltaMs).coerceIn(0, end))
    }

    fun scrub(positionMs: Long) {
        val from = scrubbedFrom ?: player.currentPosition.also {
            scrubbedFrom = it
            player.isScrubbingModeEnabled = true
        }
        // At its very end the video would be over with the finger still on the bar.
        val end = if (player.duration == C.TIME_UNSET) Long.MAX_VALUE else player.duration - END_GUARD_MS
        // Outside of this range every small movement of the finger would start a download.
        val loaded = (from - MainLoadControl.BACK_BUFFER_MS)..minOf(player.bufferedPosition, end)
        if (positionMs in loaded) player.seekTo(positionMs)
    }

    /** Does nothing when the video has ended since the seek bar was touched. */
    fun finishScrub(positionMs: Long) {
        if (!isScrubbing) return
        stopScrubbing()
        player.seekTo(positionMs)
    }

    fun cancelScrub() {
        scrubbedFrom?.let(::finishScrub)
    }

    fun stopScrubbing() {
        if (!isScrubbing) return
        scrubbedFrom = null
        player.isScrubbingModeEnabled = false
    }

    fun setLoop(startMs: Long, endMs: Long) {
        // At its very end the video would be over before the jump back.
        val latest = if (player.duration == C.TIME_UNSET) endMs else player.duration - END_GUARD_MS
        val end = endMs.coerceAtMost(latest)
        if (end - startMs < SHORTEST_LOOP_MS) return
        state.update { it.copy(loop = LoopRange(startMs, end)) }
        if (player.currentPosition !in startMs..end) player.seekTo(startMs)
    }

    /** Returns the position at which the loop has to jump back, or null without a loop. */
    fun checkLoop(positionMs: Long): Long? {
        val loop = state.value.loop ?: return null
        if (positionMs >= loop.endMs) player.seekTo(loop.startMs)
        return loop.endMs
    }

    val liveDistanceMs: Long?
        get() {
            if (state.value.video?.isLive != true || player.currentTimeline.isEmpty) return null
            val window = player.currentTimeline.getWindow(player.currentMediaItemIndex, Timeline.Window())
            return if (window.isPlaceholder) null else (window.defaultPositionMs - player.currentPosition).coerceAtLeast(0)
        }

    val isAtLiveEdge get() = liveDistanceMs.let { it != null && it < LIVE_EDGE_MS }

    fun goLive() {
        player.seekToDefaultPosition()
        player.play()
    }

    private companion object {
        const val SHORTEST_LOOP_MS = 1_000L
        const val END_GUARD_MS = 300L
        /** Streams arrive in pieces of a few seconds, so nobody is ever closer than that. */
        const val LIVE_EDGE_MS = 15_000L
    }
}
