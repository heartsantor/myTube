package io.github.heartsantor.mytube.player

import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import io.github.heartsantor.mytube.data.ChannelSettings
import io.github.heartsantor.mytube.data.local.ChannelSettingsEntity
import io.github.heartsantor.mytube.data.settings.SettingsStore
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** How fast the current video plays: as set for all videos, for its channel, or while a finger is held down. */
internal class SpeedControl(
    private val player: Player,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<PlaybackState>,
    private val settings: SettingsStore,
    private val channelSettings: ChannelSettings,
) {
    /** For every video without a speed of its own, until the player is closed. */
    var usual = 1f
    private var channel: ChannelSettingsEntity? = null
    private var holding = false
    /** Chosen for a live stream, where going faster only makes sense until the viewer has caught up. */
    private var liveSpeed = 1f

    private val isLive get() = state.value.video?.isLive == true

    /** What was chosen for one video ends with it. */
    fun leaveVideo() {
        holding = false
        liveSpeed = 1f
        setPitch(0)
    }

    /** Higher or lower, in half tones, without any change of the speed. */
    fun setPitch(halfTones: Int) {
        val pitch = halfTones.coerceIn(-PITCH_RANGE, PITCH_RANGE)
        player.playbackParameters = PlaybackParameters(player.playbackParameters.speed, pitchFactor(pitch))
        state.update { it.copy(pitch = pitch) }
    }

    fun setChannel(channel: ChannelSettingsEntity?) {
        this.channel = channel
        apply()
    }

    private fun apply() {
        val speed = if (isLive) liveSpeed else channel?.speed ?: usual
        show(speed)
    }

    private fun show(speed: Float) {
        // Somebody who already watches at 2.5x and holds the finger down wants it faster, not slower.
        player.setPlaybackSpeed(if (holding) roundSpeed(maxOf(settings.current.holdSpeed, speed + 0.5f)) else speed)
        state.update { it.copy(speed = speed) }
    }

    fun set(wanted: Float) {
        val speed = roundSpeed(wanted)
        val channel = channel
        show(speed)
        when {
            isLive -> liveSpeed = speed
            channel?.speed != null -> scope.launch {
                channelSettings.update(channel.channelId, channel.name) { it.copy(speed = speed) }
            }
            else -> usual = speed
        }
    }

    fun hold(on: Boolean) {
        holding = on
        show(state.value.speed)
    }

    /** The live picture has been reached, so there is nothing left to catch up with. */
    fun caughtUp() {
        if (!isLive || liveSpeed <= 1f) return
        liveSpeed = 1f
        apply()
    }
}

/** One octave up or down. */
const val PITCH_RANGE = 12

/** Twelve half tones double the frequency. */
internal fun pitchFactor(halfTones: Int): Float = 2f.pow(halfTones / 12f)

/** Between 0.25 and 4 in steps of 0.05. */
internal fun roundSpeed(speed: Float): Float = ((speed * 20).roundToInt() / 20f).coerceIn(0.25f, 4f)
