package io.github.heartsantor.mytube.ui.player

import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key as pressedKey
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.PagedList
import io.github.heartsantor.mytube.ui.PagedState
import io.github.heartsantor.mytube.ui.components.LoadFailed
import io.github.heartsantor.mytube.ui.components.LoadingBox
import io.github.heartsantor.mytube.ui.components.TonalButton
import kotlin.math.abs
import kotlinx.coroutines.flow.first

/** Where a list was left, for the time it is not on the screen. */
class ListPlace(var index: Int = 0, var offset: Int = 0)

@Composable
internal fun rememberListState(place: ListPlace): LazyListState {
    val list = remember(place) { LazyListState(place.index, place.offset) }
    LaunchedEffect(list) {
        snapshotFlow { list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }.collect { (index, offset) ->
            place.index = index
            place.offset = offset
        }
    }
    return list
}

@Composable
internal fun rememberGridState(place: ListPlace): LazyGridState {
    val grid = remember(place) { LazyGridState(place.index, place.offset) }
    LaunchedEffect(grid) {
        snapshotFlow { grid.firstVisibleItemIndex to grid.firstVisibleItemScrollOffset }.collect { (index, offset) ->
            place.index = index
            place.offset = offset
        }
    }
    return grid
}

/** Never shows an earlier list for a moment when another one is chosen. */
@Composable
internal fun <T> PagedList<T>.collect(): PagedState<T> = key(this) { state.collectAsStateWithLifecycle().value }

/** What [load] finds, and null until then, also right after one of the [keys] has changed. */
@Composable
internal fun <T> rememberLoaded(vararg keys: Any?, load: suspend () -> T?): T? {
    val result = remember(*keys) { mutableStateOf<T?>(null) }
    LaunchedEffect(result) { result.value = load() }
    return result.value
}

/**
 * Asks for the next page before the end of a list is reached.
 *
 * @param shown how many items are visible to the user. A page that adds nothing to them ends this, so that a
 * strict filter cannot turn into a flood of requests.
 * @return true when only the user can go on
 */
@Composable
internal fun loadAhead(list: LazyListState, paged: PagedList<*>, state: PagedState<*>, shown: Int): Boolean {
    val near by remember(list) { derivedStateOf { list.layoutInfo.run { isNearEnd(visibleItemsInfo.lastOrNull()?.index, totalItemsCount) } } }
    return loadWhen(near, paged, state, shown)
}

@Composable
internal fun loadAhead(grid: LazyGridState, paged: PagedList<*>, state: PagedState<*>, shown: Int): Boolean {
    val near by remember(grid) { derivedStateOf { grid.layoutInfo.run { isNearEnd(visibleItemsInfo.lastOrNull()?.index, totalItemsCount) } } }
    return loadWhen(near, paged, state, shown)
}

/** @param last null while nothing is visible, as in the small player */
private fun isNearEnd(last: Int?, count: Int) = last != null && last >= count - LOAD_AHEAD

@Composable
private fun loadWhen(near: Boolean, paged: PagedList<*>, state: PagedState<*>, shown: Int): Boolean {
    var asked by remember(paged) { mutableIntStateOf(0) }
    val waits = state.hasMore && !state.loading && state.error == null
    LaunchedEffect(paged, near, waits, shown) {
        if (near && waits && shown > asked) {
            asked = shown
            paged.loadMore()
        }
    }
    return waits && shown <= asked
}

/** The last row of a list that is loaded page by page. */
@Composable
internal fun PagedEnd(state: PagedState<*>, stopped: Boolean, onLoadMore: () -> Unit) {
    when {
        state.error != null -> LoadFailed(state.error, onLoadMore)
        stopped -> Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { TonalButton(stringResource(R.string.list_show_more), onLoadMore) }
        state.loading || state.hasMore -> LoadingBox()
    }
}

/**
 * As long as [following] is true, keeps the row at [index] in the upper part of the list, with a little of what
 * came before it. A finger that scrolls ends that.
 */
@Composable
internal fun FollowRow(list: LazyListState, index: Int, following: MutableState<Boolean>) {
    LaunchedEffect(list) {
        list.interactionSource.interactions.collect { if (it is DragInteraction.Start) following.value = false }
    }
    LaunchedEffect(list, index, following.value) {
        if (!following.value || index < 0) return@LaunchedEffect
        // Zero until the list has been laid out for the first time.
        val height = snapshotFlow { list.layoutInfo.viewportSize.height }.first { it > 0 }
        val isFar = abs(index - list.firstVisibleItemIndex) > FAR
        if (isFar) list.scrollToItem(index, -height / 4) else list.animateScrollToItem(index, -height / 4)
    }
}

/** Moving through the list with a remote counts as scrolling too. */
internal fun Modifier.stopsFollowing(following: MutableState<Boolean>): Modifier = onPreviewKeyEvent {
    if (it.pressedKey == Key.DirectionUp || it.pressedKey == Key.DirectionDown) following.value = false
    false
}

/** The last one that has begun at [positionMs], or -1. The list has to be sorted by time. */
internal inline fun <T> List<T>.indexAt(positionMs: Long, crossinline startMs: (T) -> Long): Int {
    // Never says "equal", so the search ends behind the last of several with the same time.
    val end = -binarySearch { if (startMs(it) <= positionMs) -1 else 1 } - 1
    return end - 1
}

private const val LOAD_AHEAD = 8

/** Rows. Running past more than these would only flicker. */
private const val FAR = 30
