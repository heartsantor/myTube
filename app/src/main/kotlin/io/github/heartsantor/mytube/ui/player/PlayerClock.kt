package io.github.heartsantor.mytube.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import io.github.heartsantor.mytube.player.PlaybackController
import kotlinx.coroutines.delay

/**
 * The player's changing values as Compose state. Read the position while drawing, not while composing.
 *
 * @param controller for live streams, which only the main player shows
 */
@Stable
class PlayerClock(private val player: Player, private val controller: PlaybackController? = null) {
    var positionMs by mutableLongStateOf(0L)
        private set
    var durationMs by mutableLongStateOf(0L)
        private set
    var bufferedMs by mutableLongStateOf(0L)
        private set
    var playing by mutableStateOf(false)
        private set
    var ended by mutableStateOf(false)
        private set
    var isLive by mutableStateOf(false)
        private set

    /** Shows what is happening right now, and not an earlier part of the stream. */
    var atLiveEdge by mutableStateOf(false)
        private set
    var behindLiveMs by mutableLongStateOf(0L)
        private set

    var speed by mutableFloatStateOf(1f)
        private set

    /** False until the running video has shown its first picture. */
    var hasPicture by mutableStateOf(false)
        internal set

    /** From 0 to 1. Before the length is known it is 0. */
    fun fraction(ms: Long = positionMs): Float = if (durationMs > 0) (ms.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    fun update() {
        positionMs = player.currentPosition.coerceAtLeast(0)
        durationMs = player.duration.takeIf { it != C.TIME_UNSET } ?: 0
        bufferedMs = player.bufferedPosition
        playing = player.playWhenReady && player.playbackState != Player.STATE_ENDED && player.playbackState != Player.STATE_IDLE
        ended = player.playbackState == Player.STATE_ENDED
        speed = player.playbackParameters.speed
        isLive = player.isCurrentMediaItemLive
        atLiveEdge = player.playWhenReady && controller?.isAtLiveEdge == true
        behindLiveMs = controller?.liveDistanceMs ?: 0
    }
}

/** @param intervalMs how often the position is read; 0 while nobody can see it */
@Composable
fun rememberPlayerClock(player: Player, intervalMs: Long, controller: PlaybackController? = null): PlayerClock {
    val clock = remember(player) { PlayerClock(player, controller) }
    DisposableEffect(player) {
        clock.hasPicture = player.videoSize.width > 0 && player.playbackState != Player.STATE_IDLE
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = clock.update()
            override fun onRenderedFirstFrame() {
                clock.hasPicture = true
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) clock.hasPicture = false
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(player, intervalMs, lifecycle) {
        clock.update()
        if (intervalMs > 0) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                clock.update()
                delay(intervalMs)
            }
        }
    }
    return clock
}
