package io.github.heartsantor.mytube.ui.shorts

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A second tap later than this is a new one. */
private const val DOUBLE_TAP_MS = 220L

/** While somebody is drumming on the picture, every further tap is meant the same way. */
private const val TAP_SERIES_MS = 500L

internal interface ShortsTaps {
    fun onTap()

    /** The second and every further quick tap. */
    fun onQuickTap(at: Offset)

    /** Returns whether holding does something right now. */
    fun onHold(): Boolean

    /** The finger moved down while holding. */
    fun onHoldDown()
    fun onRelease()
}

internal suspend fun PointerInputScope.detectShortsTaps(scope: CoroutineScope, taps: ShortsTaps) {
    var lastTap = 0L
    var inSeries = false
    var single: Job? = null
    awaitEachGesture {
        val down = awaitFirstDown()
        val up = try {
            withTimeout(viewConfiguration.longPressTimeoutMillis) { waitForUpOrCancellation() }
        } catch (_: PointerEventTimeoutCancellationException) {
            if (taps.onHold()) followHold(down, taps)
            null
        } ?: return@awaitEachGesture
        up.consume()
        inSeries = up.uptimeMillis - lastTap < if (inSeries) TAP_SERIES_MS else DOUBLE_TAP_MS
        lastTap = up.uptimeMillis
        if (inSeries) {
            single?.cancel()
            taps.onQuickTap(up.position)
        } else {
            single = scope.launch {
                delay(DOUBLE_TAP_MS)
                taps.onTap()
            }
        }
    }
}

private suspend fun AwaitPointerEventScope.followHold(down: PointerInputChange, taps: ShortsTaps) {
    var movedDown = false
    try {
        do {
            val event = awaitPointerEvent()
            val finger = event.changes.firstOrNull { it.id == down.id }
            if (!movedDown && finger != null && finger.position.y - down.position.y > 56.dp.toPx()) {
                movedDown = true
                taps.onHoldDown()
            }
            event.changes.forEach(PointerInputChange::consume)
        } while (event.changes.any { it.pressed })
    } finally {
        // Also when the page goes away under the finger.
        taps.onRelease()
    }
}

internal interface ShortsSwipes {
    /** The finger moves along the progress line, [at] goes from 0 to 1. Returns false if there is nothing to choose. */
    fun onScrub(at: Float): Boolean
    fun onScrubEnd(finished: Boolean)
    fun onSwipeLeft()
}

/** @param lineHeight a finger that starts so close to the bottom is looking for a place in the video */
internal suspend fun PointerInputScope.detectShortsSwipes(lineHeight: Dp, swipes: ShortsSwipes) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    val onLine = down.position.y > size.height - lineHeight.toPx()
    // At this edge the gesture of the system goes back.
    if (!onLine && down.position.x > size.width - 28.dp.toPx()) return@awaitEachGesture

    var moved = 0f
    val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
        change.consume()
        moved = over
    } ?: return@awaitEachGesture
    val scrubs = onLine && swipes.onScrub(start.position.x / size.width)
    val finished = horizontalDrag(start.id) { change ->
        moved += change.position.x - change.previousPosition.x
        change.consume()
        if (scrubs) swipes.onScrub(change.position.x / size.width)
    }
    when {
        scrubs -> swipes.onScrubEnd(finished)
        finished && moved < -72.dp.toPx() -> swipes.onSwipeLeft()
    }
}
