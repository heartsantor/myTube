package io.github.heartsantor.mytube.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import io.github.heartsantor.mytube.ui.channel.ChannelScreen
import io.github.heartsantor.mytube.ui.channel.PostScreen
import io.github.heartsantor.mytube.ui.home.HomeScreen
import io.github.heartsantor.mytube.ui.library.HistoryScreen
import io.github.heartsantor.mytube.ui.library.LibraryScreen
import io.github.heartsantor.mytube.ui.library.LikedScreen
import io.github.heartsantor.mytube.ui.library.MomentsScreen
import io.github.heartsantor.mytube.ui.library.WatchTimeScreen
import io.github.heartsantor.mytube.ui.playlist.LocalPlaylistScreen
import io.github.heartsantor.mytube.ui.playlist.PlaylistScreen
import io.github.heartsantor.mytube.ui.playlist.PlaylistsScreen
import io.github.heartsantor.mytube.ui.search.SearchScreen
import io.github.heartsantor.mytube.ui.settings.SettingsScreen
import io.github.heartsantor.mytube.ui.shorts.OpenedShortScreen
import io.github.heartsantor.mytube.ui.shorts.ShortsScreen
import io.github.heartsantor.mytube.ui.subscriptions.AllChannelsScreen
import io.github.heartsantor.mytube.ui.subscriptions.NotificationsScreen
import io.github.heartsantor.mytube.ui.subscriptions.SubscriptionsScreen

/**
 * Tabs change at once, as if they had always been there. Other pages come in from the side.
 *
 * @param covered the open player hides the pages
 */
@Composable
fun Pages(nav: NavHostController, covered: () -> Boolean) {
    NavHost(
        nav,
        startDestination = HomeRoute,
        enterTransition = { if (toTab()) EnterTransition.None else slideInHorizontally(tween(220)) { it / 8 } + fadeIn(tween(140)) },
        exitTransition = { if (toTab()) ExitTransition.None else fadeOut(tween(90)) },
        popEnterTransition = { EnterTransition.None },
        popExitTransition = { slideOutHorizontally(tween(180)) { it / 8 } + fadeOut(tween(120)) },
    ) {
        composable<HomeRoute> { HomeScreen() }
        composable<ShortsRoute> { ShortsScreen(covered) }
        composable<SubscriptionsRoute> { SubscriptionsScreen() }
        composable<LibraryRoute> { LibraryScreen() }

        composable<ShortRoute> { OpenedShortScreen(it.toRoute(), covered) }
        composable<SearchRoute> { SearchScreen(it.toRoute<SearchRoute>().query) }
        composable<ChannelRoute> { it.toRoute<ChannelRoute>().run { ChannelScreen(id, tab) } }
        composable<PostRoute> { PostScreen(it.toRoute()) }
        composable<PlaylistRoute> { PlaylistScreen(it.toRoute<PlaylistRoute>().id) }
        composable<AllChannelsRoute> { AllChannelsScreen() }
        composable<NotificationsRoute> { NotificationsScreen() }
        composable<HistoryRoute> { HistoryScreen() }
        composable<PlaylistsRoute> { PlaylistsScreen() }
        composable<LikedRoute> { LikedScreen() }
        composable<MomentsRoute> { MomentsScreen() }
        composable<WatchTimeRoute> { WatchTimeScreen() }
        composable<LocalPlaylistRoute> { LocalPlaylistScreen(it.toRoute<LocalPlaylistRoute>().id) }
        composable<SettingsRoute> { SettingsScreen(it.toRoute<SettingsRoute>().page) }
    }
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.toTab() =
    Tab.entries.any { it.onTouch && it.isRootOf(targetState.destination) }
