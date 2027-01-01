package io.github.heartsantor.mytube.ui.channel

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.remote.ChannelDetails
import io.github.heartsantor.mytube.data.remote.ChannelOrder
import io.github.heartsantor.mytube.data.remote.ChannelTab
import io.github.heartsantor.mytube.data.settings.ShortsPlace
import io.github.heartsantor.mytube.model.MediaItemRef
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.isWatched
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.PagedList
import io.github.heartsantor.mytube.ui.components.ActionPill
import io.github.heartsantor.mytube.ui.components.FilterPill
import io.github.heartsantor.mytube.ui.components.LoadFailed
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.MediaGrid
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.RefreshBox
import io.github.heartsantor.mytube.ui.components.RoundIconButton
import io.github.heartsantor.mytube.ui.components.ScreenBar
import io.github.heartsantor.mytube.ui.components.VideoCardSkeleton
import io.github.heartsantor.mytube.ui.components.filteredEnd
import io.github.heartsantor.mytube.ui.components.fullWidth
import io.github.heartsantor.mytube.ui.components.listEnd
import io.github.heartsantor.mytube.ui.components.loadProblem
import io.github.heartsantor.mytube.ui.components.mediaItems
import io.github.heartsantor.mytube.ui.components.rememberChannelHiding
import io.github.heartsantor.mytube.ui.components.rememberFiller
import io.github.heartsantor.mytube.ui.components.shortsColumns
import io.github.heartsantor.mytube.ui.components.shortsLines
import io.github.heartsantor.mytube.ui.components.startsFocus
import io.github.heartsantor.mytube.ui.visible
import kotlin.math.abs
import kotlinx.coroutines.launch

/** @param tab where a link leads to, see [pageTab] */
@Composable
fun ChannelScreen(id: String, tab: String?) {
    val container = LocalContainer.current
    val start = remember(tab) { pageTab(tab) }
    val model = viewModel(key = id) { ChannelViewModel(container, id, startsAtHome = start == null || start == PageTab.HOME) }
    val state by model.state.collectAsStateWithLifecycle()
    val content = state.content
    var searches by rememberSaveable { mutableStateOf(false) }
    // Keeps the open tab and the positions of the lists during a search.
    val saved = rememberSaveableStateHolder()

    if (searches && content != null) {
        ChannelSearchPage(model, content.details.channel.name) {
            searches = false
            model.endSearch()
        }
    } else {
        saved.SaveableStateProvider("page") { ChannelPage(model, state, start) { searches = true } }
    }
}

@Composable
private fun ChannelPage(model: ChannelViewModel, state: ChannelViewModel.State, start: PageTab?, onSearch: () -> Unit) {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val content = state.content
    val channel = content?.details?.channel
    val scroll = rememberHeaderScroll()
    var showMenu by rememberSaveable { mutableStateOf(false) }
    var showAbout by rememberSaveable { mutableStateOf(false) }
    val hidden by container.library.hiddenChannels.collectAsStateWithLifecycle()
    val isHidden = hidden.any { it.channelId == channel?.id }
    val hideChannel = rememberChannelHiding()

    // Loading again has failed, but the old page is still there.
    LaunchedEffect(state.error) {
        if (state.error != null && content != null) {
            messages.show(resources.getString(loadProblem(state.error).text))
            model.errorSeen()
        }
    }
    Column {
        // The name is in the header. Once that is gone, the bar has to tell where the user is.
        val headerIsGone by remember { derivedStateOf { scroll.offset < 0 && scroll.offset <= -scroll.height * 0.7f } }
        ScreenBar(if (headerIsGone) channel?.name.orEmpty() else "") {
            if (content != null) {
                if (!isHidden) RoundIconButton(Icons.Filled.Search, stringResource(R.string.channel_page_search), onSearch)
                RoundIconButton(Icons.Filled.MoreVert, stringResource(R.string.more_options), { showMenu = true })
            }
        }
        when {
            content != null -> RefreshBox(state.isLoading, model::load, Modifier.startsFocus()) {
                if (isHidden) {
                    EmptyPage(content.details, { showAbout = true }) {
                        MessageBox(stringResource(R.string.channel_page_is_hidden), stringResource(R.string.show_again)) {
                            hideChannel(content.details.channel.id, content.details.channel.name, false)
                        }
                    }
                } else {
                    ChannelPages(content, model, start, scroll) { showAbout = true }
                }
            }
            state.error != null -> Box(Modifier.startsFocus()) { LoadFailed(state.error, model::load, onLeave = LocalActions.current.back) }
            else -> Column {
                ChannelHeader(state.known, null, {})
                TabsPlaceholder()
                MediaGrid { items(6) { VideoCardSkeleton() } }
            }
        }
    }
    if (content != null) {
        if (showMenu) ChannelMenu(content.details.channel, isHidden, { showAbout = true }, model::load) { showMenu = false }
        if (showAbout) AboutSheet(content) { showAbout = false }
    }
}

/** What is known about a channel that has nothing to show. */
@Composable
private fun EmptyPage(details: ChannelDetails, onAbout: () -> Unit, message: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ChannelHeader(null, details, onAbout)
        message()
    }
}

/** The header, the tabs and a list for each of them. */
@Composable
private fun ChannelPages(content: ChannelContent, model: ChannelViewModel, start: PageTab?, scroll: HeaderScroll, onAbout: () -> Unit) {
    val details = content.details
    val isTv = LocalIsTv.current
    val settings by LocalContainer.current.settings.settings.collectAsStateWithLifecycle()
    val noShorts = ShortsPlace.CHANNELS in settings.hideShortsIn
    val tabs = remember(details, noShorts) { pageTabs(details.tabs, details.hasHome, details.hasPosts, noShorts) }
    val grids = PageTab.entries.associateWith { key(it) { rememberLazyGridState() } }
    val scope = rememberCoroutineScope()

    if (tabs.isEmpty()) return EmptyPage(details, onAbout) { MessageBox(stringResource(R.string.channel_page_empty)) }
    val pager = rememberPagerState(tabs.indexOf(start).coerceAtLeast(0)) { tabs.size }
    val open = tabs[pager.targetPage.coerceAtMost(tabs.lastIndex)]
    // A remote moves the focus instead of the list, so the header makes room as soon as the focus is below it.
    var focusIsBelow by remember { mutableStateOf(false) }
    if (isTv) LaunchedEffect(focusIsBelow) { scroll.setVisible(!focusIsBelow) }

    fun show(tab: PageTab) {
        val page = tabs.indexOf(tab)
        if (page < 0) return
        scope.launch {
            when (abs(page - pager.targetPage)) {
                0 -> {
                    grids.getValue(tab).animateScrollToItem(0)
                    scroll.setVisible(true)
                }
                1 -> pager.animateScrollToPage(page)
                // Sliding past the tabs in between would load them all.
                else -> pager.scrollToPage(page)
            }
        }
    }
    // A finger on the header moves the list as well.
    val dragsList = Modifier.scrollable(grids.getValue(open), Orientation.Vertical, reverseDirection = true)

    ScrollAwayHeader(
        scroll,
        header = { ChannelHeader(null, details, onAbout, dragsList) },
        bar = { ChannelTabRow(tabs, open, ::show, dragsList) },
    ) {
        HorizontalPager(
            pager,
            Modifier.fillMaxSize().onFocusChanged { focusIsBelow = it.hasFocus },
            key = { tabs[it] },
            userScrollEnabled = !isTv,
        ) { page ->
            val tab = tabs[page]
            val grid = grids.getValue(tab)
            when {
                tab.list != null -> ItemList(content, tab.list, grid, model)
                tab == PageTab.POSTS -> PostList(content.posts, grid)
                else -> ChannelHome(content, grid, noShorts) { shelf -> PageTab.entries.find { it.list == shelf }?.let(::show) }
            }
        }
    }
}

@Composable
private fun ItemList(content: ChannelContent, tab: ChannelTab, grid: LazyGridState, model: ChannelViewModel) {
    var order by rememberSaveable { mutableStateOf(ChannelOrder.LATEST) }
    var unwatched by rememberSaveable { mutableStateOf(false) }
    val list = content.list(tab, order)
    val state by list.state.collectAsStateWithLifecycle()
    val progress by LocalContainer.current.library.progress.collectAsStateWithLifecycle()
    val all = state.items.visible(ShortsPlace.CHANNELS)
    val items = remember(all, unwatched, if (unwatched) progress else null) {
        if (unwatched) all.filter { !progress[(it as? Video)?.id].isWatched } else all
    }
    val filler = if (unwatched) rememberFiller(order, list, state, items.size) else null
    // The first page brings them along.
    val orders = remember(content, state.loading) { content.details.orders(tab) }
    val columns = shortsColumns()
    val nothing = stringResource(R.string.nothing_here)
    val playable = tab == ChannelTab.VIDEOS && items.size > 1
    val canFilter = (tab == ChannelTab.VIDEOS || tab == ChannelTab.LIVE) && all.isNotEmpty()

    fun loadMore() {
        if (filler != null) filler.endReached(items.size) else if (state.error == null && items.isNotEmpty()) list.loadMore()
    }
    MediaGrid(state = grid, onEndReached = ::loadMore) {
        if (orders.size > 1 || playable || canFilter) {
            fullWidth("tools", bleed = true) {
                ListTools(orders, order, onOrder = {
                    order = it
                    grid.requestScrollToItem(0)
                }, if (canFilter) unwatched else null, onUnwatched = {
                    unwatched = it
                    grid.requestScrollToItem(0)
                }, if (playable) list else null, model)
            }
        }
        if (tab == ChannelTab.SHORTS) shortsLines(items.filterIsInstance<Video>(), columns) else mediaItems(items, progress)
        if (filler != null && all.isNotEmpty()) filteredEnd(filler, state, items.size, list::loadMore, nothing)
        else listEnd(state, items.isEmpty(), list::loadMore, nothing, skeletons = tab == ChannelTab.VIDEOS || tab == ChannelTab.LIVE)
    }
}

/**
 * @param unwatched null where that makes no difference
 * @param playable the list that can be played as a whole, if any
 */
@Composable
private fun ListTools(
    orders: List<ChannelOrder>,
    order: ChannelOrder,
    onOrder: (ChannelOrder) -> Unit,
    unwatched: Boolean?,
    onUnwatched: (Boolean) -> Unit,
    playable: PagedList<MediaItemRef>?,
    model: ChannelViewModel,
) {
    val actions = LocalActions.current
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (orders.size > 1) {
            items(orders, key = { it }) { FilterPill(stringResource(it.text), it == order, { onOrder(it) }) }
        }
        if (unwatched != null) {
            item("unwatched") { FilterPill(stringResource(R.string.filter_unwatched), unwatched, { onUnwatched(!unwatched) }, role = Role.Checkbox) }
        }
        if (playable != null) {
            val only = unwatched == true
            item("play") {
                ActionPill(stringResource(R.string.play_all), Icons.Filled.PlayArrow, { model.playAll(playable, only, shuffled = false, actions.play) })
            }
            item("shuffle") {
                ActionPill(stringResource(R.string.shuffle), Icons.Filled.Shuffle, { model.playAll(playable, only, shuffled = true, actions.play) })
            }
        }
    }
}

private val ChannelOrder.text
    get() = when (this) {
        ChannelOrder.LATEST -> R.string.channel_page_latest
        ChannelOrder.POPULAR -> R.string.channel_page_popular
        ChannelOrder.OLDEST -> R.string.channel_page_oldest
    }
