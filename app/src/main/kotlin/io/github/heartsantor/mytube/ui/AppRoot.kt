package io.github.heartsantor.mytube.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.local.PlaylistEntity
import io.github.heartsantor.mytube.data.remote.MixPage
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.YouTubeIds
import io.github.heartsantor.mytube.player.OpenList
import io.github.heartsantor.mytube.ui.components.FocusKeeper
import io.github.heartsantor.mytube.ui.components.LoadProblem
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.MessageHost
import io.github.heartsantor.mytube.ui.components.Messages
import io.github.heartsantor.mytube.ui.components.PlaylistPicker
import io.github.heartsantor.mytube.ui.components.VideoMenu
import io.github.heartsantor.mytube.ui.components.loadProblem
import io.github.heartsantor.mytube.ui.components.nameOf
import io.github.heartsantor.mytube.ui.components.rememberFocusKeeperState
import io.github.heartsantor.mytube.ui.player.PlayerBarHeight
import io.github.heartsantor.mytube.ui.player.PlayerHost
import io.github.heartsantor.mytube.ui.player.PlayerPlace
import io.github.heartsantor.mytube.ui.player.rememberPlayerSheet
import io.github.heartsantor.mytube.ui.shorts.OpenedShort
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Composable
fun AppRoot(
    container: AppContainer,
    isTv: Boolean,
    inPip: Boolean,
    requests: Flow<AppRequest>,
    onPlayerVisible: (Boolean) -> Unit,
    onEnterPip: (() -> Unit)?,
) {
    val nav = rememberNavController()
    val sheet = rememberPlayerSheet()
    val playing by remember { container.playback.state.map { it.video != null }.distinctUntilChanged() }.collectAsStateWithLifecycle(false)
    var menu by remember { mutableStateOf<Pair<Video, MenuEntry?>?>(null) }
    var savingVideo by remember { mutableStateOf<Video?>(null) }
    var sharedVideo by remember { mutableStateOf<YouTubeIds.Link.Video?>(null) }
    val messageScope = rememberCoroutineScope()
    val messages = remember { Messages(messageScope) }
    val resources = LocalResources.current
    val playerOpen = sheet.place == PlayerPlace.FULL
    val tabs = rememberTabs(nav, isTv, container.settings.current.firstPage)

    fun showPlayer() = if (isTv) sheet.jumpTo(PlayerPlace.FULL) else sheet.expand()

    fun uncoverPage() {
        if (sheet.place == PlayerPlace.FULL) if (isTv) sheet.jumpTo(PlayerPlace.MINI) else sheet.collapse()
    }

    fun open(route: Any) {
        uncoverPage()
        // On a TV the search and the settings are tabs too, but Back has to lead from them to the page they were opened from.
        val tab = Tab.entries.find { it.onTouch && it.route == route }
        if (tab != null) tabs.choose(tab) else if (!nav.shows(route)) nav.navigate(route)
    }

    /** Shorts have a player of their own. Inside of a mixed list they are played like everything else in it. */
    fun play(video: Video, queue: List<Video>, startMs: Long? = null) {
        if (video.isShort && queue.all(Video::isShort)) {
            val onChannel = sheet.place != PlayerPlace.FULL && nav.currentDestination?.hasRoute<ChannelRoute>() == true
            open(OpenedShort(video, queue, fromChannel = onChannel).handOver())
        } else {
            val replaced = container.playback.play(video, queue, startMs)
            showPlayer()
            if (replaced) messages.show(resources.getString(R.string.queue_replaced), resources.getString(R.string.undo), container.playback::undoPlay)
        }
    }

    /** The video starts at once, and the list it is from follows as soon as it is there. */
    fun playWithin(playlistId: String, video: Video, startMs: Long? = null) {
        play(video, listOf(video), startMs)
        fun loadList(): Unit = container.launch {
            try {
                val list = youTube.listAround(playlistId, video.id)
                playback.playWithin(list.filter { it.id == video.id || filter.value.allows(it) }, video, OpenList(playlistId, list.last().id))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val gone = loadProblem(e) == LoadProblem.GONE
                val text = if (!gone) R.string.list_not_loaded else if (MixPage.isMix(playlistId)) R.string.no_mix else R.string.list_gone
                messages.show(resources.getString(text), if (gone) null else resources.getString(R.string.try_again), onAction = ::loadList)
            }
        }
        loadList()
    }

    fun openLink(link: YouTubeIds.Link): Unit = when (link) {
        is YouTubeIds.Link.Video -> {
            val video = Video(link.id, "", isShort = link.isShort)
            val startMs = link.startSec.takeIf { it > 0 }?.times(1000)
            val list = link.playlistId
            if (list != null && !link.isShort) playWithin(list, video, startMs) else play(video, listOf(video), startMs)
        }
        is YouTubeIds.Link.Channel -> open(ChannelRoute(link.id, link.tab))
        is YouTubeIds.Link.Playlist -> open(PlaylistRoute(link.id))
        is YouTubeIds.Link.Post -> open(PostRoute(link.id))
        is YouTubeIds.Link.Own -> open(routeOf(link.place))
        is YouTubeIds.Link.Search -> open(SearchRoute(link.words))
        is YouTubeIds.Link.Other -> container.launch {
            try {
                openLink(youTube.resolve(link.url))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val problem = loadProblem(e)
                messages.show(resources.getString(if (problem == LoadProblem.GONE) R.string.link_not_known else problem.text))
            }
        }
    }

    val actions = remember(nav) {
        AppActions(
            play = { video, queue -> play(video, queue) },
            playFrom = { video, positionMs -> play(video, listOf(video), positionMs) },
            startMix = { playWithin(MixPage.of(it.id), it) },
            openChannel = { open(ChannelRoute(it)) },
            openPlaylist = { open(PlaylistRoute(it)) },
            showMenu = { video, extra -> menu = video to extra },
            save = { video ->
                container.launch {
                    val playlist = library.saveToLastUsed(video)
                    if (playlist == null) savingVideo = video
                    else messages.show(resources.getString(R.string.saved_to, resources.nameOf(playlist)), resources.getString(R.string.change)) { savingVideo = video }
                }
            },
            choosePlaylist = { savingVideo = it },
            open = ::open,
            openLink = ::openLink,
            back = { nav.popBackStack() },
            reselected = tabs.reselected,
        )
    }

    LaunchedEffect(playerOpen) { onPlayerVisible(playerOpen) }
    LaunchedEffect(requests) {
        requests.collect {
            when (it) {
                is AppRequest.OpenLink -> openLink(it.link)
                is AppRequest.Share -> sharedVideo = it.link
                is AppRequest.Search -> open(SearchRoute(it.query))
                is AppRequest.Open -> open(it.route)
                AppRequest.ShowPlayer -> if (container.playback.state.value.video != null) showPlayer()
            }
        }
    }

    CompositionLocalProvider(
        LocalContainer provides container,
        LocalMessages provides messages,
        LocalActions provides actions,
        LocalIsTv provides isTv,
        LocalContentColor provides MaterialTheme.colorScheme.onBackground,
    ) {
        val wide = isTv || LocalConfiguration.current.screenWidthDp >= 600
        var barHeight by remember { mutableIntStateOf(0) }
        val density = LocalDensity.current
        val navigationBar = WindowInsets.navigationBars.getBottom(density)
        val below = if (wide) navigationBar else barHeight
        // What plays there is a Short, and the small player would cover part of it. It is back on the next page.
        val entry by nav.currentBackStackEntryAsState()
        val onShorts = !isTv && entry?.destination?.let { it.hasRoute<ShortsRoute>() || it.hasRoute<ShortRoute>() } == true
        val miniVisible = playing && !inPip && !onShorts
        // Some televisions cut off the edges of the picture.
        val edge = if (isTv) 24.dp else 0.dp
        val keeper = rememberFocusKeeperState()

        /** Keeps something above the main menu and the keyboard, and [height] more. */
        fun Modifier.aboveBars(height: Dp) = PaddingValues(bottom = with(density) { below.toDp() } + height)
            .let { padding(it).consumeWindowInsets(it).imePadding() }

        Box(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
                .onFocusChanged { keeper.windowHasFocus = it.hasFocus },
        ) {
            // On a TV the pages are left out while the player covers them, so the focus cannot get lost there.
            val pages = rememberSaveableStateHolder()
            if (!isTv || !playerOpen) pages.SaveableStateProvider("pages") {
                Row(
                    Modifier
                        .fillMaxSize()
                        // Nothing behind the open player needs to be drawn.
                        .drawWithContent { if (sheet.expansion < 1f) drawContent() }
                        .then(if (playerOpen) Modifier.clearAndSetSemantics { } else Modifier)
                        .aboveBars(if (miniVisible) PlayerBarHeight + edge else 0.dp),
                ) {
                    if (isTv) TvDrawer(tabs) else if (wide) SideBar(tabs)
                    FocusKeeper(
                        keeper,
                        page = entry?.id,
                        Modifier.weight(1f)
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.End))
                            .padding(if (isTv) PaddingValues(start = 12.dp, top = 20.dp, end = 32.dp) else PaddingValues()),
                        free = { playerOpen || isTv && messages.asks },
                    ) {
                        Pages(nav, covered = { sheet.place == PlayerPlace.FULL })
                    }
                }
            }
            PlayerHost(
                sheet,
                with(density) { if (onShorts) -PlayerBarHeight.roundToPx() else below + edge.roundToPx() },
                inPip, onEnterPip,
            )
            MessageHost(
                messages,
                // On a TV the buttons of the player are at the lower edge, and nobody can wipe a message away.
                if (isTv && playerOpen) Modifier.align(Alignment.TopCenter).widthIn(max = 520.dp).padding(top = edge)
                else Modifier.align(Alignment.BottomCenter).widthIn(max = 520.dp)
                    .aboveBars(edge + if (miniVisible && !playerOpen) PlayerBarHeight else 0.dp),
            )
            if (!wide && !inPip) {
                BottomBar(
                    tabs,
                    Modifier.align(Alignment.BottomCenter)
                        .onSizeChanged { barHeight = it.height }
                        .graphicsLayer { translationY = size.height * sheet.expansion },
                )
            }
        }
        if (isTv) TvMenuHint()
        menu?.let { (video, extra) -> VideoMenu(video, listOfNotNull(extra)) { menu = null } }
        sharedVideo?.let { link -> SharedVideoSheet(link) { sharedVideo = null } }
        savingVideo?.let { video -> PlaylistPicker(video) { savingVideo = null } }
    }
}

/** Nothing on a card shows that it has a menu, so this is said once at every start until somebody has opened one. */
@Composable
private fun TvMenuHint() {
    val store = LocalContainer.current.settings
    val messages = LocalMessages.current
    val hint = stringResource(R.string.tv_menu_hint)
    LaunchedEffect(Unit) {
        delay(8_000)
        if (!store.settings.value.knowsVideoMenu) messages.show(hint)
    }
}

private fun routeOf(place: YouTubeIds.Place): Any = when (place) {
    YouTubeIds.Place.HOME -> HomeRoute
    YouTubeIds.Place.SUBSCRIPTIONS -> SubscriptionsRoute
    YouTubeIds.Place.HISTORY -> HistoryRoute
    YouTubeIds.Place.LIBRARY -> LibraryRoute
    YouTubeIds.Place.PLAYLISTS -> PlaylistsRoute
    YouTubeIds.Place.WATCH_LATER -> LocalPlaylistRoute(PlaylistEntity.WATCH_LATER_ID)
    YouTubeIds.Place.LIKED -> LikedRoute
}

/** Whether [route] is open already. The words of a search and the visible Short change without a new route, so those never count. */
private fun NavController.shows(route: Any): Boolean {
    if (route is SearchRoute || route is ShortRoute) return false
    val entry = currentBackStackEntry ?: return false
    return entry.destination.hasRoute(route::class) && entry.toRoute<Any>(route::class) == route
}
