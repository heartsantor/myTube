package io.github.heartsantor.mytube.ui.player

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.media3.common.VideoSize
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.settings.ResizeMode
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.player.chapterStep
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.formatSpeed
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A second tap later than this is a new one. Shorter than the system's value, so the controls answer sooner. */
private const val DOUBLE_TAP_MS = 220L

/** While jumping, single taps count as further jumps for this long. */
private const val TAP_SERIES_MS = 700L

/** Two fingers never come down at quite the same moment, so they get more time. */
private const val TWO_FINGER_TAPS_MS = 450L

/** Part of the width at each side that changes brightness or volume. */
private const val SIDE = 0.22f

/**
 * Everything a finger can do on the picture: tap for the controls, double tap to jump, hold to play faster,
 * swipe into and out of full screen, slide along the sides for brightness and volume, pinch to fill the screen or to
 * look at a part of the picture.
 * A double tap with two fingers goes from chapter to chapter.
 */
@Composable
fun GestureLayer(
    title: String,
    settings: Settings,
    clock: PlayerClock,
    ui: PlayerUi,
    fullscreen: Boolean,
    onFullscreen: (Boolean) -> Unit,
) {
    val container = LocalContainer.current
    val controller = container.playback
    val haptics = LocalHapticFeedback.current
    val resources = LocalResources.current
    val activity = LocalActivity.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val stepMs by rememberUpdatedState(settings.seekStepSec * 1000L)
    val setFullscreen by rememberUpdatedState(onFullscreen)
    DisposableEffect(controller) { onDispose { ui.endBoost(controller) } }

    var saying by remember { mutableStateOf<Job?>(null) }
    fun say(text: String) {
        saying?.cancel()
        ui.feedback = text
        saying = scope.launch {
            delay(900)
            ui.feedback = null
        }
    }

    fun setResizeMode(mode: ResizeMode) {
        container.launch { this.settings.update { it.copy(resizeMode = mode) } }
        say(resources.getString(if (mode == ResizeMode.ZOOM) R.string.fills_screen else R.string.original_size))
    }

    val taps = remember(scope) {
        object : TapListener {
            override fun onTap() = ui.toggleControls()

            override fun onSeries(x: Float, count: Int) {
                when {
                    x < 0.4f -> seekBy(-stepMs)
                    x > 0.6f -> seekBy(stepMs)
                    count == 1 -> controller.togglePlay()
                }
            }

            private fun seekBy(ms: Long) {
                if (ui.tappedSeekMs * ms < 0) ui.tappedSeekMs = 0
                controller.seekBy(ms)
                ui.tappedSeekMs += ms
            }

            override fun onHold(): Boolean {
                if (!clock.playing || clock.isLive || ui.boost == Boost.LOCKED) return false
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                ui.startBoost(controller)
                return true
            }

            override fun onHoldDown() {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                ui.lockBoost()
            }

            override fun onRelease() {
                if (ui.boost == Boost.HELD) ui.endBoost(controller)
            }
        }
    }

    val sides = remember(activity) { SideSliders(context, activity) }
    DisposableEffect(sides) { onDispose(sides::restoreBrightness) }
    val showControls = stringResource(R.string.show_controls)
    Box(
        Modifier
            .fillMaxSize()
            .semantics {
                contentDescription = title
                onClick(showControls) { ui.show(); true }
            }
            .pointerInput(taps) { detectTaps(scope, taps) }
            .pointerInput(controller) {
                detectTwoFingerDoubleTaps { x ->
                    val chapters = controller.state.value.details?.chapters.orEmpty()
                    val chapter = chapterStep(controller.player.currentPosition, chapters, forward = x > 0.5f)
                    if (chapter != null) {
                        controller.player.seekTo(chapter.startMs)
                        say(chapter.title)
                    }
                }
            }
            .pointerInput(fullscreen, settings.gestures, settings.hideRelated, sides) {
                detectSwipes(
                    fullscreen = fullscreen,
                    sides = sides.takeIf { settings.gestures && fullscreen },
                    onLevel = { brightness, level ->
                        ui.feedback = resources.getString(if (brightness) R.string.brightness_level else R.string.volume_level, (level * 100).roundToInt())
                    },
                    onEnd = { ui.feedback = null },
                    onUp = { if (!fullscreen) setFullscreen(true) else if (!settings.hideRelated) ui.open(Panel.RELATED) },
                    onDown = { setFullscreen(false) },
                )
            }
            // The last one is asked first, so moving an enlarged picture never counts as a swipe.
            .pointerInput(fullscreen) {
                if (!fullscreen) return@pointerInput
                detectZoom(
                    ui.zoom,
                    onZoom = { ui.feedback = formatSpeed((ui.zoom.scale * 10).roundToInt() / 10f) },
                    onEnd = {
                        val mode = container.settings.current.resizeMode
                        val result = pinched(ui.zoom.scale, filling(controller.player.videoSize, size), fills = mode == ResizeMode.ZOOM)
                        if (result != Pinched.FREE) ui.zoom.reset()
                        when (result) {
                            Pinched.FIT -> setResizeMode(ResizeMode.FIT)
                            Pinched.FILL -> setResizeMode(ResizeMode.ZOOM)
                            Pinched.FREE -> say(formatSpeed((ui.zoom.scale * 10).roundToInt() / 10f))
                            Pinched.NOTHING -> ui.feedback = null
                        }
                    },
                )
            },
    )
}

private fun filling(video: VideoSize, screen: IntSize): Float {
    if (video.width == 0 || video.height == 0 || screen.height == 0) return 1f
    val shape = video.width * video.pixelWidthHeightRatio / video.height / (screen.width.toFloat() / screen.height)
    return maxOf(shape, 1 / shape)
}

private interface TapListener {
    fun onTap()

    /** Second and further quick taps; [x] goes from 0 at the left edge to 1. */
    fun onSeries(x: Float, count: Int)

    /** Returns whether holding does something right now. */
    fun onHold(): Boolean

    /** The finger moved down while holding. */
    fun onHoldDown()
    fun onRelease()
}

private suspend fun PointerInputScope.detectTaps(scope: CoroutineScope, listener: TapListener) {
    var lastTap = 0L
    var lastX = 0f
    var series = 0
    var single: Job? = null
    awaitEachGesture {
        val down = awaitFirstDown()
        val up = try {
            withTimeout(viewConfiguration.longPressTimeoutMillis) { waitForUpOrCancellation() }
        } catch (_: PointerEventTimeoutCancellationException) {
            if (listener.onHold()) followHold(down, listener)
            null
        } ?: return@awaitEachGesture
        up.consume()

        val x = up.position.x / size.width
        val sincePrevious = up.uptimeMillis - lastTap
        val continues = abs(x - lastX) < 0.3f && sincePrevious < if (series > 0) TAP_SERIES_MS else DOUBLE_TAP_MS
        lastTap = up.uptimeMillis
        lastX = x
        if (continues) {
            single?.cancel()
            series++
            listener.onSeries(x, series)
        } else {
            series = 0
            single = scope.launch {
                delay(DOUBLE_TAP_MS)
                listener.onTap()
            }
        }
    }
}

private suspend fun AwaitPointerEventScope.followHold(down: PointerInputChange, listener: TapListener) {
    var movedDown = false
    do {
        val event = awaitPointerEvent()
        val finger = event.changes.firstOrNull { it.id == down.id }
        if (!movedDown && finger != null && finger.position.y - down.position.y > 56.dp.toPx()) {
            movedDown = true
            listener.onHoldDown()
        }
        event.changes.forEach(PointerInputChange::consume)
    } while (event.changes.any { it.pressed })
    listener.onRelease()
}

/** @param onDoubleTap gets the middle between the fingers, from 0 at the left edge to 1 */
private suspend fun PointerInputScope.detectTwoFingerDoubleTaps(onDoubleTap: (x: Float) -> Unit) {
    var lastTap = 0L
    awaitEachGesture {
        // Seen before everything else, so that two fingers never count as a tap with one.
        val first = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val starts = mutableMapOf(first.id to first.position)
        var moved = false
        var upAt = first.uptimeMillis
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            event.changes.forEach { finger ->
                val start = starts.getOrPut(finger.id) { finger.position }
                // Two fingers are less steady than one.
                if ((finger.position - start).getDistance() > viewConfiguration.touchSlop * 2) moved = true
                if (starts.size > 1 && finger.changedToDown()) finger.consume()
                upAt = finger.uptimeMillis
            }
        } while (event.changes.any { it.pressed })

        if (starts.size != 2 || moved || upAt - first.uptimeMillis > viewConfiguration.longPressTimeoutMillis) return@awaitEachGesture
        if (upAt - lastTap < TWO_FINGER_TAPS_MS) {
            lastTap = 0
            onDoubleTap(starts.values.map { it.x }.average().toFloat() / size.width)
        } else {
            lastTap = upAt
        }
    }
}

private suspend fun PointerInputScope.detectSwipes(
    fullscreen: Boolean,
    sides: SideSliders?,
    onLevel: (brightness: Boolean, level: Float) -> Unit,
    onEnd: () -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit,
) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    // The edges belong to the gestures of the system.
    val edge = 28.dp.toPx()
    if (fullscreen && (down.position.y < edge || down.position.y > size.height - edge)) return@awaitEachGesture

    var moved = 0f
    val start = awaitVerticalTouchSlopOrCancellation(down.id) { change, over ->
        // Downwards the whole player follows the finger, which is not handled here.
        if (fullscreen || over < 0) {
            change.consume()
            moved = over
        }
    } ?: return@awaitEachGesture

    val x = down.position.x / size.width
    val brightness = x < SIDE
    if (sides != null && (brightness || x > 1 - SIDE)) {
        var level = sides.level(brightness)
        try {
            verticalDrag(start.id) { change ->
                level = (level - (change.position.y - change.previousPosition.y) / size.height * 1.3f).coerceIn(0f, 1f)
                change.consume()
                sides.set(brightness, level)
                onLevel(brightness, level)
            }
        } finally {
            // Also when the phone is turned under the finger.
            onEnd()
        }
        return@awaitEachGesture
    }
    val finished = verticalDrag(start.id) { change ->
        moved += change.position.y - change.previousPosition.y
        change.consume()
    }
    val enough = 48.dp.toPx()
    if (finished) when {
        moved < -enough -> onUp()
        moved > enough && fullscreen -> onDown()
    }
}

/** Brightness of this window and volume of the device, both from 0 to 1. */
private class SideSliders(context: Context, private val activity: Activity?) {
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val resolver = context.contentResolver

    fun level(brightness: Boolean): Float {
        if (!brightness) return audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val own = activity?.window?.attributes?.screenBrightness ?: -1f
        if (own >= 0) return own
        // The scale of the system's value is not the same on every device, but it is a fair place to start.
        val system = android.provider.Settings.System.getInt(resolver, android.provider.Settings.System.SCREEN_BRIGHTNESS, 128)
        return (system / 255f).coerceIn(0f, 1f)
    }

    fun set(brightness: Boolean, level: Float) {
        if (brightness) setBrightness(level.coerceAtLeast(0.01f))
        else audio.setStreamVolume(AudioManager.STREAM_MUSIC, (level * audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)).roundToInt(), 0)
    }

    fun restoreBrightness() = setBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)

    private fun setBrightness(value: Float) {
        activity?.window?.let { it.attributes = it.attributes.apply { screenBrightness = value } }
    }
}
