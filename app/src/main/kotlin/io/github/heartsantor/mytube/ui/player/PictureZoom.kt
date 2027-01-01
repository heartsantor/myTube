package io.github.heartsantor.mytube.ui.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.toSize

/** How much larger the picture is than the settings make it, and how far it is moved away from the middle. */
@Stable
class PictureZoom {
    var scale by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set
    val isOn get() = scale > 1f

    /**
     * What is between the fingers stays there.
     *
     * @param at between the fingers, seen from the middle of the screen
     */
    fun pinch(factor: Float, at: Offset, moved: Offset, screen: Size) {
        val next = (scale * factor).coerceIn(SMALLEST, LARGEST)
        place(next, (offset - at) * (next / scale) + at + moved, screen)
    }

    fun move(by: Offset, screen: Size) = place(scale, offset + by, screen)

    fun reset() {
        scale = 1f
        offset = Offset.Zero
    }

    private fun place(scale: Float, offset: Offset, screen: Size) {
        // The edge of the picture never comes into the screen.
        val x = (screen.width * (scale - 1) / 2).coerceAtLeast(0f)
        val y = (screen.height * (scale - 1) / 2).coerceAtLeast(0f)
        this.scale = scale
        this.offset = Offset(offset.x.coerceIn(-x, x), offset.y.coerceIn(-y, y))
    }

    private companion object {
        /** A little smaller while the fingers are down shows that it can be made smaller. */
        const val SMALLEST = 0.8f
        const val LARGEST = 8f
    }
}

/** What two fingers mean once they are gone. */
internal enum class Pinched { FIT, FILL, FREE, NOTHING }

/**
 * @param scale of the picture at the end, where 1 is the size it had without any zoom
 * @param filling how much a picture that fits has to grow until nothing around it stays black
 * @param fills whether it does so already
 */
internal fun pinched(scale: Float, filling: Float, fills: Boolean): Pinched = when {
    scale < 0.89f -> Pinched.FIT
    scale < 1.12f -> Pinched.NOTHING
    !fills && scale < filling * 1.15f -> Pinched.FILL
    else -> Pinched.FREE
}

/** Two fingers change the size of the picture. As soon as it is larger, one finger moves it. */
internal suspend fun PointerInputScope.detectZoom(zoom: PictureZoom, onZoom: () -> Unit, onEnd: () -> Unit) = awaitEachGesture {
    awaitFirstDown(requireUnconsumed = false)
    val screen = size.toSize()
    var withTwo = false
    var moves = false
    var way = Offset.Zero
    do {
        val event = awaitPointerEvent()
        val fingers = event.changes.count { it.pressed }
        if (fingers > 1) {
            withTwo = true
            val at = event.calculateCentroid(useCurrent = false)
            if (at.isSpecified) zoom.pinch(event.calculateZoom(), at - screen.center, event.calculatePan(), screen)
            onZoom()
            event.changes.forEach(PointerInputChange::consume)
        } else if (zoom.isOn && fingers == 1) {
            val moved = event.changes.first { it.pressed }.positionChange()
            way += moved
            if (way.getDistance() > viewConfiguration.touchSlop) moves = true
            if (moves || withTwo) {
                zoom.move(moved, screen)
                event.changes.forEach(PointerInputChange::consume)
            }
        } else if (withTwo) {
            event.changes.forEach(PointerInputChange::consume)
        }
    } while (event.changes.any { it.pressed })
    if (withTwo) onEnd()
}
