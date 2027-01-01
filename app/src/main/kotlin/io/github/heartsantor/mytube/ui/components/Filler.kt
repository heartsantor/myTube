package io.github.heartsantor.mytube.ui.components

import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.PagedList
import io.github.heartsantor.mytube.ui.PagedState
import io.github.heartsantor.mytube.ui.counted

/**
 * Loads more of a list by itself while a filter leaves too little of it on the screen. After [MAX_PAGES] pages that
 * brought almost nothing only the user can go on, or a strict filter could turn into a flood of requests.
 */
@Stable
class Filler {
    private var wanted by mutableIntStateOf(STEP)
    private var pages by mutableIntStateOf(0)

    /** @param shown how many items the filter lets through */
    fun isLoading(state: PagedState<*>, shown: Int) = state.loading || isShort(state, shown) && pages < MAX_PAGES

    /** Waits for [goOn]. */
    fun isPaused(state: PagedState<*>, shown: Int) = !state.loading && isShort(state, shown) && pages >= MAX_PAGES

    private fun isShort(state: PagedState<*>, shown: Int) = state.hasMore && state.error == null && shown < wanted

    /** To be called after every change. */
    fun fill(state: PagedState<*>, shown: Int, loadMore: () -> Unit) {
        if (state.loading || !isShort(state, shown) || pages >= MAX_PAGES) return
        pages++
        loadMore()
    }

    /** Somebody has scrolled to the end of the [shown] items. */
    fun endReached(shown: Int) {
        if (shown < wanted) return
        wanted = shown + STEP
        pages = 0
    }

    fun goOn() {
        pages = 0
    }

    private companion object {
        /** About a screen full. */
        const val STEP = 10
        const val MAX_PAGES = 5
    }
}

/** @param filter starts anew when it changes */
@Composable
fun rememberFiller(filter: Any?, list: PagedList<*>, state: PagedState<*>, shown: Int): Filler {
    val filler = remember(filter, list) { Filler() }
    LaunchedEffect(filler, state, shown, filler.isLoading(state, shown)) { filler.fill(state, shown, list::loadMore) }
    return filler
}

/** The same as [listEnd] for a list that [filler] completes. */
fun LazyGridScope.filteredEnd(filler: Filler, state: PagedState<*>, shown: Int, onLoadMore: () -> Unit, emptyText: String) {
    when {
        filler.isLoading(state, shown) -> fullWidth("loading") { LoadingBox() }
        filler.isPaused(state, shown) -> fullWidth("paused") {
            MessageBox(counted(R.plurals.filter_looked_through, state.items.size.toLong()), stringResource(R.string.list_show_more), filler::goOn)
        }
        else -> listEnd(state, shown == 0, onLoadMore, emptyText)
    }
}
