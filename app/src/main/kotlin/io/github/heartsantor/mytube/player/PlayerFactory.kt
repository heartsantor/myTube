package io.github.heartsantor.mytube.player

import android.app.ActivityManager
import android.content.Context
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultAllocator

private const val MB = 1024 * 1024

/** The one player for watching and listening. */
@OptIn(UnstableApi::class)
internal fun mainPlayer(
    context: Context,
    loadControl: MainLoadControl,
    stableVolume: StableVolume,
    limit: () -> QualityLimit,
): ExoPlayer {
    val renderers = object : DefaultRenderersFactory(context) {
        override fun buildAudioSink(
            context: Context,
            enableFloatOutput: Boolean,
            enableAudioOutputPlaybackParameters: Boolean,
        ): AudioSink = DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParameters)
            .setAudioProcessors(arrayOf(stableVolume))
            .build()
    }
    return ExoPlayer.Builder(context, renderers.setEnableDecoderFallback(true))
        .setTrackSelector(trackSelector(context, limit))
        .setLoadControl(loadControl)
        // Exact enough for everybody, and a picture close by is shown without decoding everything before it.
        .setSeekParameters(SeekParameters(SEEK_TOLERANCE_US, SEEK_TOLERANCE_US))
        // For the buttons in the notification and on headsets.
        .setSeekBackIncrementMs(STEP_MS)
        .setSeekForwardIncrementMs(STEP_MS)
        .setAudioAttributes(movieSound, /* handleAudioFocus = */ true)
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .build()
}

/** A player for previews and short videos. It starts quickly and never holds much in memory. */
@OptIn(UnstableApi::class)
internal fun smallPlayer(context: Context, audioFocus: Boolean, limit: () -> QualityLimit): ExoPlayer =
    ExoPlayer.Builder(context, DefaultRenderersFactory(context).setEnableDecoderFallback(true))
        .setTrackSelector(trackSelector(context, limit))
        .setLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(/* min */ 5_000, /* max */ 15_000, /* start */ 500, /* after stall */ 1_000)
                .setTargetBufferBytes(12 * MB)
                .build(),
        )
        .setAudioAttributes(movieSound, audioFocus)
        .setHandleAudioBecomingNoisy(audioFocus)
        .build()

private val movieSound: AudioAttributes = AudioAttributes.Builder()
    .setUsage(C.USAGE_MEDIA)
    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
    .build()

@OptIn(UnstableApi::class)
private fun trackSelector(context: Context, limit: () -> QualityLimit) =
    DefaultTrackSelector(context, LimitedTrackSelectionFactory(limit)).apply {
        // The limit knows the screen. A second opinion here would load everything again when the quality changes.
        parameters = buildUponParameters().clearViewportSizeConstraints().build()
    }

private const val SEEK_TOLERANCE_US = 500_000L
private const val STEP_MS = 10_000L

/**
 * Loads in pieces of up to a minute, so that the radio can rest in between, and keeps the last seconds for
 * jumping back.
 */
@OptIn(UnstableApi::class)
internal class MainLoadControl(context: Context) : DefaultLoadControl(
    DefaultAllocator(/* trimOnReset = */ true, C.DEFAULT_BUFFER_SEGMENT_SIZE),
    /* minBufferMs = */ MIN_BUFFER_MS,
    /* minBufferForLocalPlaybackMs = */ MIN_BUFFER_MS,
    /* maxBufferMs = */ MAX_BUFFER_MS,
    /* maxBufferForLocalPlaybackMs = */ MAX_BUFFER_MS,
    /* bufferForPlaybackMs = */ START_MS,
    /* bufferForPlaybackForLocalPlaybackMs = */ START_MS,
    /* bufferForPlaybackAfterRebufferMs = */ AFTER_STALL_MS,
    /* bufferForPlaybackAfterRebufferForLocalPlaybackMs = */ AFTER_STALL_MS,
    /* targetBufferBytes = */ bufferBytes(context),
    /* prioritizeTimeOverSizeThresholds = */ false,
    /* prioritizeTimeOverSizeThresholdsForLocalPlayback = */ false,
    /* backBufferDurationMs = */ BACK_BUFFER_MS,
    /* retainBackBufferFromKeyframe = */ true,
) {
    /** Sound is small. Ten minutes at once let the phone sleep while somebody listens with the screen off. */
    @Volatile var soundOnly = false
    private var loadingSound = true

    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean {
        if (!soundOnly) return super.shouldContinueLoading(parameters)
        val loadedBytes = getAllocator(parameters.playerId).totalBytesAllocated
        loadingSound = when {
            parameters.bufferedDurationUs < SOUND_MIN_US -> true
            parameters.bufferedDurationUs > SOUND_MAX_US || loadedBytes > SOUND_MAX_BYTES -> false
            else -> loadingSound
        }
        return loadingSound
    }

    companion object {
        /** So much of what was just watched stays in memory. */
        const val BACK_BUFFER_MS = 15_000

        private const val MIN_BUFFER_MS = 20_000
        private const val MAX_BUFFER_MS = 60_000
        private const val START_MS = 1_000
        private const val AFTER_STALL_MS = 2_000
        private const val SOUND_MIN_US = 120_000_000L
        private const val SOUND_MAX_US = 600_000_000L
        private const val SOUND_MAX_BYTES = 24 * MB

        /** The buffer lies in the app's own memory, of which some TV boxes allow very little. */
        private fun bufferBytes(context: Context): Int =
            (context.getSystemService(ActivityManager::class.java).memoryClass / 4).coerceIn(32, 96) * MB
    }
}
