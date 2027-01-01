package io.github.heartsantor.mytube.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.WatchedVideo
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.VideoProgress
import io.github.heartsantor.mytube.ui.HomeRoute
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.MenuEntry
import io.github.heartsantor.mytube.ui.OnReselect
import io.github.heartsantor.mytube.ui.PagedList
import io.github.heartsantor.mytube.ui.components.CardShape
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.FocusRestorer
import io.github.heartsantor.mytube.ui.components.ScreenPadding
import io.github.heartsantor.mytube.ui.components.SectionTitle
import io.github.heartsantor.mytube.ui.components.TonalButton
import io.github.heartsantor.mytube.ui.components.VideoCard
import io.github.heartsantor.mytube.ui.components.loadProblem
import io.github.heartsantor.mytube.ui.components.remembersFocus
import io.github.heartsantor.mytube.ui.components.returnsToSameCard
import io.github.heartsantor.mytube.ui.visible

private val CardWidth = 250.dp

/** Rows of cards, which a remote gets through faster than through one long list. */
@Composable
fun TvHome() {
    val container = LocalContainer.current
    val model = viewModel { TvHomeViewModel(container) }
    val rows = model.rows.collectAsStateWithLifecycle().value
    val topics by model.topics.collectAsStateWithLifecycle()
    val progress by container.library.progress.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    var focused by rememberSaveable { mutableIntStateOf(-1) }
    var changingTopics by rememberSaveable { mutableStateOf(false) }
    var choosingTopics by rememberSaveable { mutableStateOf(false) }
    LifecycleStartEffect(model) {
        model.reloadIfOld()
        onStopOrDispose { }
    }
    OnReselect(HomeRoute, list, model::reload)
    if (rows == null) return

    // The list holds on to the row it shows first, so a new one above it would stay out of sight.
    DisposableEffect(rows.size) {
        if (list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0) list.requestScrollToItem(0)
        onDispose { }
    }
    // The row below the focus is loaded as well. Without cards in it, the focus could not go there.
    LaunchedEffect(rows, topics.keys) {
        snapshotFlow { list.layoutInfo.visibleItemsInfo.map { it.index } + (focused + 1) }.collect { needed ->
            needed.forEach { index -> (rows.getOrNull(index) as? TvRow.About)?.let { model.load(it.list) } }
        }
    }
    if (changingTopics) OwnTopicsSheet({ changingTopics = false }, onChoose = { choosingTopics = true }) {}
    if (choosingTopics) TopicSheet(container.feeds.pickedTopics, { choosingTopics = false }, model::chooseTopics)
    ShelfScrolling {
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 32.dp)) {
            itemsIndexed(rows, key = { _, row -> row.key }) { index, row ->
                Column(
                    Modifier
                        .onFocusChanged { if (it.hasFocus) focused = index }
                        // While the next row is loading, the focus would jump over it to somewhere further down.
                        .focusProperties {
                            onExit = {
                                if (requestedFocusDirection == FocusDirection.Down && model.isLoading(rows.getOrNull(index + 1))) cancelFocusChange()
                            }
                        }
                        .focusGroup(),
                ) {
                    when (row) {
                        TvRow.Question ->
                            TopicQuestion(model::chooseTopics, Modifier.padding(horizontal = ScreenPadding).widthIn(max = 560.dp))
                        is TvRow.Unfinished -> UnfinishedRow(row.videos, progress)
                        is TvRow.ForYou -> VideoRow(stringResource(R.string.for_you), row.key, row.videos.visible(), progress)
                        is TvRow.FromChannels ->
                            VideoRow(stringResource(R.string.home_from_channels), row.key, row.videos.visible(), progress)
                        is TvRow.About -> TopicRow(row, topics[row.list], progress)
                    }
                }
            }
            item("choose") {
                ChoiceRow(
                    stringResource(R.string.home_topics), { changingTopics = true },
                    Modifier.padding(top = 16.dp).width(CardWidth), icon = Icons.Outlined.Tune,
                )
            }
        }
    }
}

private val TvRow.key: String
    get() = when (this) {
        TvRow.Question -> "question"
        is TvRow.Unfinished -> "unfinished"
        is TvRow.ForYou -> "forYou"
        is TvRow.FromChannels -> "channels"
        is TvRow.About -> "$list"
    }

@Composable
private fun UnfinishedRow(unfinished: List<WatchedVideo>, progress: Map<String, VideoProgress>) {
    val videos = remember(unfinished) { unfinished.map(WatchedVideo::video) }.visible()
    VideoRow(stringResource(R.string.continue_watching), "unfinished", videos, progress, rememberRemoval(unfinished))
}

/** @param list null until the row has come into view */
@Composable
private fun TopicRow(row: TvRow.About, list: PagedList<Video>?, progress: Map<String, VideoProgress>) {
    val title = row.list.label()
    val state = list?.state?.collectAsStateWithLifecycle()?.value
    val videos = state?.items.orEmpty().visible()
    when {
        videos.isNotEmpty() -> VideoRow(title, row.key, videos, progress, onEndReached = { list?.loadMore() })
        state == null || state.loading -> {
            RowTitle(title)
            SkeletonRow()
        }
        state.error != null -> {
            RowTitle(title)
            Row(
                Modifier.padding(horizontal = ScreenPadding, vertical = 24.dp),
                Arrangement.spacedBy(24.dp),
                Alignment.CenterVertically,
            ) {
                Text(stringResource(loadProblem(state.error).text), Modifier.widthIn(max = 560.dp), MaterialTheme.colorScheme.onSurfaceVariant)
                TonalButton(stringResource(R.string.try_again), list::refresh)
            }
        }
    }
}

@Composable
private fun VideoRow(
    title: String,
    key: String,
    videos: List<Video>,
    progress: Map<String, VideoProgress>,
    menuEntry: (Video) -> MenuEntry? = { null },
    onEndReached: () -> Unit = {},
) {
    if (videos.isEmpty()) return
    val actions = LocalActions.current
    RowTitle(title)
    LazyRow(
        Modifier.returnsToSameCard(),
        contentPadding = PaddingValues(horizontal = ScreenPadding),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        items(videos, key = Video::id) { video ->
            VideoCard(
                video = video,
                progress = progress[video.id],
                onClick = { actions.play(video, listOf(video)) },
                onMenu = { actions.showMenu(video, menuEntry(video)) },
                modifier = Modifier.width(CardWidth).remembersFocus("$key:${video.id}"),
                showAvatar = false,
            )
        }
        item("end") { LaunchedEffect(videos.size) { onEndReached() } }
    }
}

@Composable
private fun RowTitle(text: String) = SectionTitle(text, Modifier.padding(horizontal = ScreenPadding))

/** As high as a row with cards, so the rows below it stay where they are. */
@Composable
private fun SkeletonRow() {
    val color = MaterialTheme.colorScheme.surfaceVariant
    Row(Modifier.padding(horizontal = ScreenPadding), Arrangement.spacedBy(14.dp)) {
        repeat(3) {
            Column(Modifier.width(CardWidth), Arrangement.spacedBy(8.dp)) {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(CardShape).background(color))
                Box(Modifier.fillMaxWidth(0.8f).height(14.dp).clip(CardShape).background(color))
                Box(Modifier.padding(bottom = 40.dp).fillMaxWidth(0.5f).height(12.dp).clip(CardShape).background(color))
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
