package io.github.heartsantor.mytube.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.YouTubeIds
import io.github.heartsantor.mytube.ui.channel.ChannelScreen
import io.github.heartsantor.mytube.ui.components.VideoMenu
import io.github.heartsantor.mytube.ui.components.focusFrame
import io.github.heartsantor.mytube.ui.home.HomeScreen
import io.github.heartsantor.mytube.ui.library.HistoryScreen
import io.github.heartsantor.mytube.ui.library.LibraryScreen
import io.github.heartsantor.mytube.ui.player.MiniPlayer
import io.github.heartsantor.mytube.ui.player.PlayerScreen
import io.github.heartsantor.mytube.ui.playlist.LocalPlaylistScreen
import io.github.heartsantor.mytube.ui.playlist.PlaylistScreen
import io.github.heartsantor.mytube.ui.search.SearchScreen
import io.github.heartsantor.mytube.ui.settings.SettingsScreen
import io.github.heartsantor.mytube.ui.subscriptions.SubscriptionsScreen
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

@Serializable data object HomeRoute
@Serializable data class SearchRoute(val query: String? = null)
@Serializable data object SubscriptionsRoute
@Serializable data object LibraryRoute
@Serializable data object SettingsRoute
@Serializable data object HistoryRoute
@Serializable data object PlayerRoute
@Serializable data class ChannelRoute(val id: String)
@Serializable data class PlaylistRoute(val id: String)
@Serializable data class LocalPlaylistRoute(val id: Long)

/** Something outside the UI, such as a shared link, asks to show a screen. */
sealed interface AppRequest {
    data class OpenLink(val link: YouTubeIds.Link) : AppRequest
    data class Search(val query: String) : AppRequest
    data object ShowPlayer : AppRequest
}

private enum class TopLevel(val route: Any, @StringRes val label: Int, val icon: ImageVector) {
    HOME(HomeRoute, R.string.nav_home, Icons.Filled.Home),
    SEARCH(SearchRoute(), R.string.nav_search, Icons.Filled.Search),
    SUBSCRIPTIONS(SubscriptionsRoute, R.string.nav_subscriptions, Icons.Filled.Subscriptions),
    LIBRARY(LibraryRoute, R.string.nav_library, Icons.Filled.VideoLibrary),
    SETTINGS(SettingsRoute, R.string.nav_settings, Icons.Filled.Settings),
}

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
    val entry by nav.currentBackStackEntryAsState()
    val playback by container.playback.state.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf<Pair<Video, MenuEntry?>?>(null) }
    val onPlayer = entry?.destination?.hasRoute<PlayerRoute>() == true

    fun showPlayer() = nav.navigate(PlayerRoute) { launchSingleTop = true }
    fun openLink(link: YouTubeIds.Link) = when (link) {
        is YouTubeIds.Link.Video -> {
            container.playback.play(Video(link.id, ""), startMs = link.startSec.takeIf { it > 0 }?.times(1000))
            showPlayer()
        }
        is YouTubeIds.Link.Channel -> nav.navigate(ChannelRoute(link.id))
        is YouTubeIds.Link.Playlist -> nav.navigate(PlaylistRoute(link.id))
    }

    val actions = remember(nav) {
        AppActions(
            play = { video, queue ->
                container.playback.play(video, queue)
                showPlayer()
            },
            openChannel = { nav.navigate(ChannelRoute(it)) },
            openPlaylist = { nav.navigate(PlaylistRoute(it)) },
            showMenu = { video, extra -> menu = video to extra },
        )
    }
    LaunchedEffect(onPlayer) { onPlayerVisible(onPlayer) }
    LaunchedEffect(requests) {
        requests.collect {
            when (it) {
                is AppRequest.OpenLink -> openLink(it.link)
                is AppRequest.Search -> nav.navigate(SearchRoute(it.query))
                AppRequest.ShowPlayer -> if (container.playback.state.value.video != null) showPlayer()
            }
        }
    }

    CompositionLocalProvider(
        LocalContainer provides container,
        LocalActions provides actions,
        LocalIsTv provides isTv,
        LocalContentColor provides MaterialTheme.colorScheme.onBackground,
    ) {
        val wide = isTv || LocalConfiguration.current.screenWidthDp >= 600
        val miniPlayer: @Composable (Modifier) -> Unit = { modifier ->
            playback.video?.let { if (!onPlayer) MiniPlayer(it, ::showPlayer, modifier) }
        }
        Row(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            if (wide && !onPlayer) Rail(nav, isTv)
            Column(Modifier.weight(1f)) {
                Box(
                    Modifier.weight(1f).then(
                        if (onPlayer) Modifier
                        else Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.End))
                            .padding(if (isTv) PaddingValues(top = 20.dp, end = 32.dp) else PaddingValues()),
                    ),
                ) {
                    NavHost(nav, startDestination = HomeRoute) {
                        composable<HomeRoute> { HomeScreen() }
                        composable<SearchRoute> { SearchScreen(it.toRoute<SearchRoute>().query, ::openLink) }
                        composable<SubscriptionsRoute> { SubscriptionsScreen() }
                        composable<LibraryRoute> {
                            LibraryScreen({ nav.navigate(HistoryRoute) }, { id -> nav.navigate(LocalPlaylistRoute(id)) })
                        }
                        composable<SettingsRoute> { SettingsScreen() }
                        composable<HistoryRoute> { HistoryScreen(nav::popBackStack) }
                        composable<ChannelRoute> { ChannelScreen(it.toRoute<ChannelRoute>().id, nav::popBackStack) }
                        composable<PlaylistRoute> { PlaylistScreen(it.toRoute<PlaylistRoute>().id, nav::popBackStack) }
                        composable<LocalPlaylistRoute> { LocalPlaylistScreen(it.toRoute<LocalPlaylistRoute>().id, nav::popBackStack) }
                        composable<PlayerRoute> { PlayerScreen(inPip, onEnterPip, nav::popBackStack) }
                    }
                }
                if (wide) {
                    miniPlayer(Modifier.navigationBarsPadding())
                } else if (!onPlayer) {
                    miniPlayer(Modifier)
                    BottomBar(nav)
                }
            }
        }
        menu?.let { (video, extra) -> VideoMenu(video, extra) { menu = null } }
    }
}

private fun NavHostController.openTopLevel(item: TopLevel) = navigate(item.route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
private fun isSelected(nav: NavHostController, item: TopLevel): Boolean {
    val entry by nav.currentBackStackEntryAsState()
    return entry?.destination?.hasRoute(item.route::class) == true
}

@Composable
private fun BottomBar(nav: NavHostController) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        TopLevel.entries.forEach { item ->
            NavigationBarItem(
                selected = isSelected(nav, item),
                onClick = { nav.openTopLevel(item) },
                icon = { Icon(item.icon, null) },
                label = { Text(stringResource(item.label), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall) },
            )
        }
    }
}

@Composable
private fun Rail(nav: NavHostController, isTv: Boolean) {
    val selected = TopLevel.entries.find { isSelected(nav, it) }
    // Pages such as a channel belong to no tab, so the last one stays the way back into the rail.
    var entry by remember { mutableStateOf(selected ?: TopLevel.entries.first()) }
    LaunchedEffect(selected) { if (selected != null) entry = selected }
    val entryFocus = remember { FocusRequester() }
    NavigationRail(
        Modifier.padding(start = if (isTv) 16.dp else 0.dp)
            .focusProperties { onEnter = { entryFocus.requestFocus() } }
            .focusGroup(),
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Spacer(Modifier.weight(1f))
        TopLevel.entries.forEach { item ->
            val interaction = remember { MutableInteractionSource() }
            NavigationRailItem(
                selected = item == selected,
                onClick = { nav.openTopLevel(item) },
                icon = { Icon(item.icon, null) },
                modifier = Modifier
                    .then(if (item == entry) Modifier.focusRequester(entryFocus) else Modifier)
                    .focusFrame(interaction, RoundedCornerShape(16.dp))
                    .padding(6.dp),
                label = { Text(stringResource(item.label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                interactionSource = interaction,
            )
        }
        Spacer(Modifier.weight(1f))
    }
}
