package io.github.heartsantor.mytube.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import io.github.heartsantor.mytube.ui.components.BarScroll
import kotlinx.coroutines.launch

/** Tapping the open tab [route] again goes to the top of its [list], and from there loads it again. */
@Composable
fun OnReselect(route: Any, list: LazyListState, onRefresh: () -> Unit) =
    OnReselect(route, { list.canScrollBackward }, { list.scrollToTop() }, onRefresh)

@Composable
fun OnReselect(route: Any, grid: LazyGridState, onRefresh: () -> Unit) =
    OnReselect(route, { grid.canScrollBackward }, { grid.scrollToTop() }, onRefresh)

/** Also brings back the [bar] above the [grid], which only notices when a finger scrolls. */
@Composable
fun OnReselect(route: Any, grid: LazyGridState, bar: BarScroll, onRefresh: () -> Unit) =
    OnReselect(route, { grid.canScrollBackward }, { grid.scrollToTop(bar) }, onRefresh)

@Composable
private fun OnReselect(route: Any, isScrolled: () -> Boolean, toTop: suspend () -> Unit, onRefresh: () -> Unit) {
    val reselected = LocalActions.current.reselected
    val refresh by rememberUpdatedState(onRefresh)
    LaunchedEffect(route, reselected) {
        // A finger on the list cancels the way to the top, but that must not end the listening.
        reselected.collect { if (it == route) if (isScrolled()) launch { toTop() } else refresh() }
    }
}

// From far down the way would take too long to animate, so it starts close to the top.
private suspend fun LazyListState.scrollToTop() {
    if (firstVisibleItemIndex > 6) scrollToItem(6)
    animateScrollToItem(0)
}

suspend fun LazyGridState.scrollToTop(bar: BarScroll? = null) {
    bar?.reset()
    if (firstVisibleItemIndex > 6) scrollToItem(6)
    animateScrollToItem(0)
}
