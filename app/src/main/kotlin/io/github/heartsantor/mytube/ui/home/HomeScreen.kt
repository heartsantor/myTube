package io.github.heartsantor.mytube.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.remote.MUSIC_CHART
import io.github.heartsantor.mytube.data.remote.Topic
import io.github.heartsantor.mytube.ui.HomeRoute
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.OnReselect
import io.github.heartsantor.mytube.ui.components.BarScroll
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.CollapsingPage
import io.github.heartsantor.mytube.ui.components.FilterPill
import io.github.heartsantor.mytube.ui.components.PagedGrid
import io.github.heartsantor.mytube.ui.components.PillRow
import io.github.heartsantor.mytube.ui.components.RefreshBox
import io.github.heartsantor.mytube.ui.components.TopBar
import io.github.heartsantor.mytube.ui.components.fullWidth
import io.github.heartsantor.mytube.ui.components.rememberBarScroll
import io.github.heartsantor.mytube.ui.scrollToTop
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

@Composable
fun HomeScreen() {
    if (LocalIsTv.current) TvHome() else TouchHome()
}

@Composable
private fun TouchHome() {
    val container = LocalContainer.current
    val model = viewModel { HomeViewModel(container) }
    val feed by model.feed.state.collectAsStateWithLifecycle()
    var chosen by rememberSaveable { mutableStateOf<HomeList>(HomeList.All) }
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val own = settings.ownTopics
    var changingTopics by rememberSaveable { mutableStateOf(false) }
    var choosingTopics by rememberSaveable { mutableStateOf(false) }
    val bar = rememberBarScroll()
    val places = rememberSaveableStateHolder()
    val toTop = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }

    LifecycleStartEffect(model) {
        model.feed.refreshIfOld()
        onStopOrDispose { }
    }

    fun choose(list: HomeList) {
        if (list == chosen) {
            toTop.tryEmit(Unit)
        } else {
            if (model.forgetIfOld(list)) places.removeState(list)
            chosen = list
            bar.reset()
        }
    }

    // Its pill is gone.
    LaunchedEffect(own) { (chosen as? HomeList.Own)?.let { if (!own.hasTopic(it.words)) choose(HomeList.All) } }
    if (changingTopics) {
        OwnTopicsSheet({ changingTopics = false }, onChoose = { choosingTopics = true }) { words ->
            choose(HomeList.Own(own.find { it.equals(words, ignoreCase = true) } ?: words))
        }
    }
    if (choosingTopics) TopicSheet(container.feeds.pickedTopics, { choosingTopics = false }, model::chooseTopics)
    CollapsingPage(
        bar = {
            Column {
                TopBar()
                // The order is only known once the list from the last time has been read.
                val lists = remember(feed.ready, feed.liked, own) { if (feed.ready) homeLists(own, feed.liked) else listOf(HomeList.All) }
                Pills(lists, chosen, ::choose) { changingTopics = true }
            }
        },
        scroll = bar,
    ) { top ->
        val list = chosen
        places.SaveableStateProvider(list) {
            val grid = rememberLazyGridState()
            // A finger on the list cancels the way to the top, but that must not end the listening.
            LaunchedEffect(grid) { toTop.collect { launch { grid.scrollToTop(bar) } } }
            if (list == HomeList.All) {
                // Back first goes to the top, as people know it, and only then out of the app.
                val isScrolled by remember { derivedStateOf { grid.canScrollBackward } }
                BackHandler(isScrolled) { toTop.tryEmit(Unit) }
                FeedPage(model, feed, grid, bar, top)
            } else {
                BackHandler { choose(HomeList.All) }
                ListPage(model, list, grid, bar, top)
            }
        }
    }
}

/** After the lists comes a way to change what they are about. Holding one of the person's own topics leads there as well. */
@Composable
private fun Pills(lists: List<HomeList>, chosen: HomeList, onChoose: (HomeList) -> Unit, onChangeTopics: () -> Unit) {
    val row = rememberLazyListState()
    val place = lists.indexOf(chosen)
    // The neighbour before it stays visible, so it is clear that there is more on both sides.
    LaunchedEffect(place) { if (place >= 0) row.animateScrollToItem((place - 1).coerceAtLeast(0)) }
    PillRow(
        items = lists,
        selected = chosen,
        label = { it.label() },
        onSelect = onChoose,
        onHold = { list -> onChangeTopics.takeIf { list is HomeList.Own } },
        state = row,
        trailing = {
            if (lists.size > 1) FilterPill(stringResource(R.string.topic_add), false, onChangeTopics, icon = Icons.Filled.Add, role = Role.Button)
        },
    )
}

@Composable
private fun ListPage(model: HomeViewModel, list: HomeList, grid: LazyGridState, bar: BarScroll, top: Dp) {
    val videos = remember(model, list) { model.videos(list) }
    val state by videos.state.collectAsStateWithLifecycle()
    val progress by LocalContainer.current.library.progress.collectAsStateWithLifecycle()
    OnReselect(HomeRoute, grid, bar, videos::refresh)
    RefreshBox(state.refreshing, videos::refresh, top = top) {
        PagedGrid(state, progress, videos::loadMore, gridState = grid, top = top) {
            if (list == HomeList.About(Topic.MUSIC)) fullWidth("chart", bleed = true) { MusicChart() }
        }
    }
}

@Composable
private fun MusicChart() {
    val actions = LocalActions.current
    ChoiceRow(stringResource(R.string.home_music_chart), { actions.openPlaylist(MUSIC_CHART) }, icon = Icons.AutoMirrored.Filled.TrendingUp)
}
