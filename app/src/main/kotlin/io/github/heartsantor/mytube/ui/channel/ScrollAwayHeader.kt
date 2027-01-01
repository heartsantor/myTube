package io.github.heartsantor.mytube.ui.channel

import androidx.compose.animation.core.animate
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt

/**
 * Moves a header away before the list below it scrolls, and brings it back once that list is at its top. This way
 * several lists can share one header, each with its own position.
 */
@Stable
class HeaderScroll(offset: Float = 0f) : NestedScrollConnection {
    /** 0 when the header is fully visible, minus its height when it is gone. */
    var offset by mutableFloatStateOf(offset)
        private set

    /** Turning the screen changes it. A header that was out of sight stays there. */
    var height = 0
        set(value) {
            offset = if (field > 0 && offset <= -field) -value.toFloat() else offset.coerceAtLeast(-value.toFloat())
            field = value
        }

    override fun onPreScroll(available: Offset, source: NestedScrollSource) =
        if (available.y < 0) Offset(0f, moveBy(available.y)) else Offset.Zero

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) =
        if (available.y > 0) Offset(0f, moveBy(available.y)) else Offset.Zero

    /** Returns how much of the way there was room for. */
    private fun moveBy(distance: Float): Float {
        val before = offset
        offset = (before + distance).coerceIn(-height.toFloat(), 0f)
        return offset - before
    }

    suspend fun setVisible(visible: Boolean) = animate(offset, if (visible) 0f else -height.toFloat()) { value, _ -> offset = value }
}

@Composable
fun rememberHeaderScroll() = rememberSaveable(saver = Saver({ it.offset }, ::HeaderScroll)) { HeaderScroll() }

/** @param bar stays at the top when [header] is gone */
@Composable
fun ScrollAwayHeader(
    scroll: HeaderScroll,
    header: @Composable () -> Unit,
    bar: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    Layout(
        contents = listOf({ Box { header() } }, { Box { bar() } }, { Box { content() } }),
        modifier = Modifier.fillMaxSize().clipToBounds().nestedScroll(scroll),
    ) { (headers, bars, contents), constraints ->
        val anyHeight = constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)
        val top = headers.first().measure(anyHeight)
        val middle = bars.first().measure(anyHeight)
        val rest = (constraints.maxHeight - middle.height).coerceAtLeast(0)
        val below = contents.first().measure(constraints.copy(minHeight = rest, maxHeight = rest))
        layout(constraints.maxWidth, constraints.maxHeight) {
            // Not before, because then every step of the scrolling would measure everything again.
            scroll.height = top.height
            val y = scroll.offset.roundToInt()
            below.place(0, y + top.height + middle.height)
            top.place(0, y)
            middle.place(0, y + top.height)
        }
    }
}
