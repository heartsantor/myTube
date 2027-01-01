package io.github.heartsantor.mytube.ui.home

import androidx.activity.compose.ReportDrawn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.settings.ShortsPlace
import io.github.heartsantor.mytube.ui.HomeRoute
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.OnReselect
import io.github.heartsantor.mytube.ui.components.BarScroll
import io.github.heartsantor.mytube.ui.components.LoadFailed
import io.github.heartsantor.mytube.ui.components.LoadProblem
import io.github.heartsantor.mytube.ui.components.LoadingBox
import io.github.heartsantor.mytube.ui.components.MediaGrid
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.PrimaryButton
import io.github.heartsantor.mytube.ui.components.RefreshBox
import io.github.heartsantor.mytube.ui.components.VideoCardSkeleton
import io.github.heartsantor.mytube.ui.components.fullWidth
import io.github.heartsantor.mytube.ui.components.loadProblem
import io.github.heartsantor.mytube.ui.components.mediaItems
import io.github.heartsantor.mytube.ui.visible

/** The list behind "All": large cards without an end, and between the first ones what was not watched to the end and Shorts. */
@Composable
fun FeedPage(model: HomeViewModel, state: HomeFeedState, grid: LazyGridState, bar: BarScroll, top: Dp) {
    val container = LocalContainer.current
    val feed = model.feed
    val extras = model.extras.collectAsStateWithLifecycle().value
    val progress by container.library.progress.collectAsStateWithLifecycle()
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    OnReselect(HomeRoute, grid, bar, feed::refresh)
    if (!state.ready || extras == null) return

    StayInPlace(grid, bar, state.builtAt, state.refreshError != null)
    if (state.videos.isNotEmpty()) ReportDrawn()
    val columns by remember { derivedStateOf { grid.layoutInfo.maxSpan.coerceAtLeast(1) } }
    val videos = state.videos.visible()
    val places = shelfPlaces(columns)
    RefreshBox(state.refreshing, feed::refresh, top = top) {
        MediaGrid(state = grid, top = top, onEndReached = { if (state.moreError == null) feed.loadMore() }) {
            if (extras.asksForTopics) fullWidth("question") { TopicQuestion(model::chooseTopics) }
            if (state.refreshError != null && videos.isNotEmpty()) fullWidth("old") { OldListLine(state.refreshError, feed::refresh) }
            mediaItems(videos.take(places.unfinished), progress)
            if (extras.unfinished.isNotEmpty()) {
                fullWidth("unfinished", bleed = true) { UnfinishedShelf(extras.unfinished, progress) }
            }
            mediaItems(videos.take(places.shorts).drop(places.unfinished), progress)
            if (ShortsPlace.HOME !in settings.hideShortsIn && videos.isNotEmpty() && state.shorts?.isEmpty() != true) {
                fullWidth("shorts", bleed = true) { HomeShorts(state.shorts, feed::loadShorts) }
            }
            mediaItems(videos.drop(places.shorts), progress)
            when {
                state.moreError != null -> fullWidth("error") { LoadFailed(state.moreError, feed::loadMore) }
                state.refreshError != null && videos.isEmpty() -> fullWidth("error") { LoadFailed(state.refreshError, feed::refresh) }
                // Also when everything in the list is hidden. Being at the end of it then asks for more.
                videos.isEmpty() && !state.atEnd ->
                    items(columns * 2, key = { "skeleton$it" }, contentType = { "skeleton" }) { VideoCardSkeleton() }
                state.loading -> fullWidth("loading") { LoadingBox() }
                videos.isEmpty() -> fullWidth("empty") { MessageBox(stringResource(R.string.nothing_here)) }
            }
        }
    }
    NewVideos(state.hasNewer, bar, top, feed::showNewer)
}

/** After how many cards a shelf comes. */
data class ShelfPlaces(val unfinished: Int, val shorts: Int)

/** A shelf takes the whole width, so the rows of a grid above it have to be full. */
fun shelfPlaces(columns: Int) = ShelfPlaces(
    unfinished = columns,
    shorts = maxOf(2 * columns, (4 + columns - 1) / columns * columns),
)

/**
 * A new list begins at its top. Apart from that a list holds on to the card it shows first, so a line that
 * appears above this card would stay out of sight.
 */
@Composable
private fun StayInPlace(grid: LazyGridState, bar: BarScroll, builtAt: Long, line: Boolean) {
    var shown by rememberSaveable { mutableLongStateOf(builtAt) }
    DisposableEffect(builtAt, line) {
        if (builtAt != shown) bar.reset()
        val isAtTop = grid.firstVisibleItemIndex == 0 && grid.firstVisibleItemScrollOffset == 0
        if (builtAt != shown || isAtTop) grid.requestScrollToItem(0)
        shown = builtAt
        onDispose { }
    }
}

/** What is stored can still be used, so this does not get in the way. */
@Composable
private fun OldListLine(error: Exception, onRetry: () -> Unit) {
    val problem = loadProblem(error)
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(problem.icon ?: Icons.Outlined.CloudOff, null, Modifier.size(18.dp), tint = color)
        Text(
            stringResource(if (problem == LoadProblem.OFFLINE) R.string.home_offline else problem.text),
            Modifier.weight(1f).padding(horizontal = 12.dp),
            style = MaterialTheme.typography.bodySmall,
            color = color,
        )
        TextButton(onRetry) { Text(stringResource(R.string.try_again), color = MaterialTheme.colorScheme.onSurface) }
    }
}

/** Offers the newer list. It leaves together with the [bar], so it is never in the way while somebody reads on. */
@Composable
private fun NewVideos(visible: Boolean, bar: BarScroll, top: Dp, onShow: () -> Unit) {
    Box(Modifier.fillMaxSize().graphicsLayer { translationY = bar.offset * 2 }, Alignment.TopCenter) {
        AnimatedVisibility(visible, Modifier.padding(top = top + 4.dp), enter = fadeIn(), exit = fadeOut()) {
            PrimaryButton(stringResource(R.string.home_new_videos), onShow, icon = Icons.Filled.ArrowUpward)
        }
    }
}
