package io.github.heartsantor.mytube.ui.home

import androidx.annotation.StringRes
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.remote.HomeFeed
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.VideoProgress
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.PagedList
import io.github.heartsantor.mytube.ui.PagedState
import io.github.heartsantor.mytube.ui.components.FocusRestorer
import io.github.heartsantor.mytube.ui.components.LoadingBox
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.ScreenPadding
import io.github.heartsantor.mytube.ui.components.SectionTitle
import io.github.heartsantor.mytube.ui.components.VideoCard
import io.github.heartsantor.mytube.ui.components.remembersFocus
import io.github.heartsantor.mytube.ui.visible
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** The rows made from what is stored on the device. */
data class LocalRows(val unfinished: List<Video>, val fresh: List<Video>, val forYou: List<Video>)

class HomeViewModel(container: AppContainer) : ViewModel() {
    private val library = container.library
    private val lists = HomeFeed.entries.associateWith { feed ->
        PagedList(viewModelScope, Video::key) { container.youTube.homeFeed(feed) }
    }

    /** Null until read. Showing the other rows first would leave these above the visible part of the list. */
    val localRows = combine(library.unfinished(), library.feed(group = null), library.forYou()) { unfinished, feed, forYou ->
        LocalRows(unfinished.map { it.video }, feed.take(30), forYou)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val feeds = combine(lists.map { (feed, list) -> list.state.map { feed to it } }) { it.toList() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun refresh() = lists.values.forEach { it.refresh() }
    fun loadMore(feed: HomeFeed) = lists.getValue(feed).loadMore()
}

@Composable
fun HomeScreen() {
    val container = LocalContainer.current
    val model = viewModel { HomeViewModel(container) }
    val progress by container.library.progress.collectAsStateWithLifecycle()
    val localRows by model.localRows.collectAsStateWithLifecycle()
    val feeds by model.feeds.collectAsStateWithLifecycle()
    val local = localRows ?: return
    val isTv = LocalIsTv.current
    val pullState = rememberPullToRefreshState()
    val listState = rememberLazyListState()
    // The list holds on to the row it shows first, so a new one above it would stay out of sight.
    DisposableEffect(local.unfinished.isEmpty(), local.fresh.isEmpty(), local.forYou.isEmpty()) {
        if (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0) listState.requestScrollToItem(0)
        onDispose {}
    }

    val allFailed = feeds.isNotEmpty() && feeds.all { (_, s) -> s.error != null && s.items.isEmpty() }
    PullToRefreshBox(
        isRefreshing = false,
        onRefresh = model::refresh,
        // Scrolling with a remote would pull it out a little.
        indicator = { if (!isTv) PullToRefreshDefaults.Indicator(pullState, false, Modifier.align(Alignment.TopCenter)) },
        state = pullState,
    ) {
        ShelfScrolling {
            LazyColumn(Modifier.fillMaxSize(), listState, contentPadding = PaddingValues(bottom = 32.dp)) {
                localRow("unfinished", R.string.continue_watching, local.unfinished, progress)
                localRow("fresh", R.string.from_subscriptions, local.fresh, progress)
                localRow("forYou", R.string.for_you, local.forYou, progress)
                if (allFailed) {
                    item("offline") {
                        MessageBox(stringResource(R.string.load_failed), stringResource(R.string.try_again), model::refresh)
                    }
                } else {
                    feeds.forEach { (feed, state) -> feedRow(feed, state, progress) { model.loadMore(feed) } }
                }
            }
        }
    }
}

/** Keeps the title of a row visible when a remote moves the focus up to its cards. */
@Composable
private fun ShelfScrolling(content: @Composable () -> Unit) {
    val title = with(LocalDensity.current) { 56.dp.toPx() }
    val spec = remember(title) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = when {
                offset < title -> offset - title
                offset + size > containerSize -> minOf(offset + size - containerSize, offset - title)
                else -> 0f
            }
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec) { FocusRestorer(content) }
}

private fun LazyListScope.localRow(
    key: String,
    @StringRes title: Int,
    videos: List<Video>,
    progress: Map<String, VideoProgress>,
) {
    if (videos.isNotEmpty()) item(key) { VideoShelf(stringResource(title), videos.visible(), progress) }
}

private fun LazyListScope.feedRow(
    feed: HomeFeed,
    state: PagedState<Video>,
    progress: Map<String, VideoProgress>,
    onLoadMore: () -> Unit,
) {
    // A feed that fails or is empty in this country is left out instead of showing an error.
    if (state.items.isEmpty() && !state.loading) return
    item(feed.name) {
        val videos = state.items.visible()
        VideoShelf(stringResource(feed.title), videos, progress, loading = state.loading && videos.isEmpty(), onLoadMore)
    }
}

private val HomeFeed.title: Int
    @StringRes get() = when (this) {
        HomeFeed.MUSIC -> R.string.feed_music
        HomeFeed.GAMING -> R.string.feed_gaming
        HomeFeed.NEWS -> R.string.feed_news
        HomeFeed.TRAILERS -> R.string.feed_trailers
        HomeFeed.LIVE -> R.string.feed_live
    }

@Composable
private fun VideoShelf(
    title: String,
    videos: List<Video>,
    progress: Map<String, VideoProgress>,
    loading: Boolean = false,
    onLoadMore: () -> Unit = {},
) {
    val actions = LocalActions.current
    SectionTitle(title, Modifier.padding(horizontal = ScreenPadding))
    if (loading) return LoadingBox()
    LazyRow(
        // Remembers the last card, so moving down and up again returns to it.
        Modifier.focusGroup(),
        contentPadding = PaddingValues(horizontal = ScreenPadding),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        items(videos, key = { it.id }) { video ->
            VideoCard(
                video = video,
                progress = progress[video.id],
                onClick = { actions.play(video, listOf(video)) },
                onMenu = { actions.showMenu(video, null) },
                modifier = Modifier.width(250.dp).remembersFocus("$title:${video.id}"),
            )
        }
        item { androidx.compose.runtime.LaunchedEffect(videos.size) { onLoadMore() } }
    }
}
