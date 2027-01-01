package io.github.heartsantor.mytube.ui.playlist

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.heartsantor.mytube.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** The place of a row in the list, in pixels. */
internal data class RowPlace(val key: Any, val top: Int, val height: Int) {
    val middle get() = top + height / 2f
}

/**
 * The row that has to make room for [dragged], which the finger holds at [top]; null while it is close
 * to its own place. A row gives way as soon as the dragged one covers half of it.
 *
 * @param others the other movable rows on the screen, from top to bottom
 */
internal fun rowToReplace(dragged: RowPlace, top: Float, others: List<RowPlace>): RowPlace? =
    if (top > dragged.top) others.lastOrNull { it.top > dragged.top && it.middle < top + dragged.height }
    else others.firstOrNull { it.top < dragged.top && it.middle > top }

/**
 * Moves rows of a lazy list by their handles and scrolls when one is held at an edge. Rows only change
 * places with others of the same content type.
 */
@Stable
class ReorderState(
    private val list: LazyListState,
    private val scope: CoroutineScope,
    /** How close to an edge the list starts to scroll. */
    private val edge: Float,
    private val onMove: (from: Any, to: Any) -> Unit,
    private val onDrop: () -> Unit,
    private val haptic: (HapticFeedbackType) -> Unit,
) {
    /** The key of the row in the hand of the user, or on its way to its new place. */
    var dragged by mutableStateOf<Any?>(null)
        private set

    private var top by mutableFloatStateOf(0f)
    private var startTop = 0f
    private var job: Job? = null

    /** The layout in which a row was moved last. Its places are wrong until the list is laid out again. */
    private var outdated: LazyListLayoutInfo? = null

    private val row: LazyListItemInfo? get() = list.layoutInfo.visibleItemsInfo.find { it.key == dragged }

    /** How far the dragged row is drawn away from its place. */
    val shift: Float get() = row?.let { top - it.offset } ?: 0f

    fun start(key: Any) {
        dragged = key
        top = row?.offset?.toFloat() ?: return drop()
        startTop = top
        haptic(HapticFeedbackType.GestureThresholdActivate)
        job?.cancel()
        job = scope.launch { scrollAtEdges() }
    }

    fun drag(distance: Float) {
        top += distance
        makeRoom()
    }

    fun drop() {
        haptic(HapticFeedbackType.GestureEnd)
        onDrop()
        job?.cancel()
        job = scope.launch {
            // If it changed places a moment ago, the list has not been laid out with it yet.
            withFrameNanos { }
            val place = row?.offset?.toFloat()
            if (place != null) animate(top, place) { value, _ -> top = value }
            dragged = null
        }
    }

    private fun makeRoom() {
        val layout = list.layoutInfo
        val row = row ?: return
        if (layout === outdated) return
        val others = layout.visibleItemsInfo.filter { it.key != row.key && it.contentType == row.contentType }.map { it.place }
        val target = rowToReplace(row.place, top, others) ?: return
        // The list follows its first row; without this it would run after it when that one moves.
        list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        outdated = layout
        onMove(row.key, target.key)
        haptic(HapticFeedbackType.SegmentTick)
    }

    private suspend fun scrollAtEdges() {
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val distance = scrollSpeed() * (now - last) / 1e9f
            last = now
            if (distance != 0f && list.scrollBy(distance) != 0f) makeRoom()
        }
    }

    /** Pixels per second, faster the closer the row is to the edge. */
    private fun scrollSpeed(): Float {
        val row = row ?: return 0f
        val layout = list.layoutInfo
        val above = layout.viewportStartOffset + edge - top
        val below = top + row.size - (layout.viewportEndOffset - edge)
        return when {
            // The rows end here; further up are only the headers.
            above > 0 && top < startTop -> if (isFirst(row) && row.offset > top) 0f else -speed(above)
            below > 0 && top > startTop -> speed(below)
            else -> 0f
        }
    }

    private fun speed(depth: Float) = (depth / edge).coerceAtMost(1f) * edge * 12

    private fun isFirst(row: LazyListItemInfo) =
        list.layoutInfo.visibleItemsInfo.find { it.index == row.index - 1 }?.let { it.contentType != row.contentType } ?: (row.index == 0)

    private val LazyListItemInfo.place get() = RowPlace(key, offset, size)
}

@Composable
fun rememberReorderState(
    list: LazyListState,
    onMove: (from: Any, to: Any) -> Unit,
    onDrop: () -> Unit,
): ReorderState {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val edge = with(LocalDensity.current) { 80.dp.toPx() }
    val currentOnMove by rememberUpdatedState(onMove)
    val currentOnDrop by rememberUpdatedState(onDrop)
    return remember(list, edge) {
        ReorderState(
            list, scope, edge,
            onMove = { from, to -> currentOnMove(from, to) },
            onDrop = { currentOnDrop() },
            haptic = haptics::performHapticFeedback,
        )
    }
}

/** Draws the dragged row where the finger is, above the others. */
fun Modifier.reorderable(state: ReorderState): Modifier = zIndex(1f).graphicsLayer {
    translationY = state.shift
    shadowElevation = 8.dp.toPx()
}

@Composable
fun DragHandle(state: ReorderState, key: Any) {
    // The end of a drag is not reported for a row that leaves the screen, for example when the device is turned.
    DisposableEffect(state, key) { onDispose { if (state.dragged == key) state.drop() } }
    Box(
        Modifier.size(width = 48.dp, height = 72.dp).pointerInput(state, key) {
            detectVerticalDragGestures(
                onDragStart = { state.start(key) },
                onDragEnd = state::drop,
                onDragCancel = state::drop,
            ) { change, distance ->
                change.consume()
                state.drag(distance)
            }
        },
        Alignment.Center,
    ) { Icon(Icons.Filled.DragHandle, stringResource(R.string.drag_to_move), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
}
