package io.github.heartsantor.mytube.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.Player
import kotlinx.coroutines.delay

/** The player's changing values as Compose state. */
@Stable
class PlayerClock(private val player: Player) {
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

    fun update() {
        positionMs = player.currentPosition.coerceAtLeast(0)
        durationMs = player.duration.takeIf { it != C.TIME_UNSET } ?: 0
        bufferedMs = player.bufferedPosition
        playing = player.playWhenReady && player.playbackState != Player.STATE_ENDED && player.playbackState != Player.STATE_IDLE
        ended = player.playbackState == Player.STATE_ENDED
    }
}

@Composable
fun rememberPlayerClock(player: Player): PlayerClock {
    val clock = remember(player) { PlayerClock(player) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = clock.update()
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    LaunchedEffect(player) {
        while (true) {
            clock.update()
            delay(250)
        }
    }
    return clock
}

fun Player.togglePlay() = when {
    playbackState == Player.STATE_ENDED -> {
        seekTo(0)
        play()
    }
    playWhenReady -> pause()
    else -> play()
}
