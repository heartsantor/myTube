package io.github.heartsantor.mytube.ui

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.settings.StartPage
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * [onTv] and [onTouch] say in which main menu a tab is.
 *
 * @param page what the settings call it; null for what is always there
 */
enum class Tab(
    val route: Any,
    @StringRes val label: Int,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
    val page: StartPage? = null,
    val onTouch: Boolean = true,
    val onTv: Boolean = true,
) {
    // On a touch screen the search is in the top bar, and the settings are on the page "You".
    SEARCH(SearchRoute(), R.string.nav_search, Icons.Filled.Search, Icons.Filled.Search, onTouch = false),
    HOME(HomeRoute, R.string.nav_home, Icons.Outlined.Home, Icons.Filled.Home, StartPage.HOME),
    SHORTS(ShortsRoute, R.string.nav_shorts, Icons.Outlined.Bolt, Icons.Filled.Bolt, StartPage.SHORTS),
    SUBSCRIPTIONS(SubscriptionsRoute, R.string.nav_subscriptions, Icons.Outlined.Subscriptions, Icons.Filled.Subscriptions, StartPage.SUBSCRIPTIONS),
    LIBRARY(LibraryRoute, R.string.nav_library, Icons.Outlined.AccountCircle, Icons.Filled.AccountCircle, StartPage.LIBRARY),
    SETTINGS(SettingsRoute(), R.string.nav_settings, Icons.Outlined.Settings, Icons.Filled.Settings, onTouch = false),
    ;

    fun isRootOf(destination: NavDestination?) = destination?.hasRoute(route::class) == true
}

/** The tabs in the order of [pages]. A hidden one is there for as long as somebody is on it. */
internal fun List<Tab>.shownFor(pages: List<StartPage>, current: Tab): List<Tab> {
    val (chosen, fixed) = partition { it.page != null }
    val shown = pages.mapNotNull { page -> chosen.find { it.page == page } }
    return fixed.filter { it < Tab.HOME } + shown + listOfNotNull(current.takeIf { it in chosen && it !in shown }) + fixed.filter { it > Tab.HOME }
}

/** The main menu. Every tab remembers the pages opened in it. */
@Stable
class Tabs(private val nav: NavHostController, isTv: Boolean, initial: Tab, private val onChange: (Tab) -> Unit) {
    val items = Tab.entries.filter { if (isTv) it.onTv else it.onTouch }

    /** The tab the visible page belongs to. */
    var current by mutableStateOf(initial)
        private set

    val reselected = MutableSharedFlow<Any>(extraBufferCapacity = 1)

    /** Chosen again, a tab first returns to its main page and then to the top of it. */
    fun choose(tab: Tab) {
        when {
            tab != current -> {
                nav.navigate(tab.route) {
                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
                select(tab)
            }
            tab.isRootOf(nav.currentDestination) -> reselected.tryEmit(tab.route)
            else -> nav.popBackStack(tab.route::class, inclusive = false)
        }
    }

    /** Home lies below all other tabs, so Back leads to it. Every other page belongs to the tab it was opened in. */
    fun follow(destination: NavDestination) {
        if (Tab.HOME.isRootOf(destination)) select(Tab.HOME)
    }

    private fun select(tab: Tab) {
        current = tab
        onChange(tab)
    }
}

@Composable
fun rememberTabs(nav: NavHostController, isTv: Boolean, startPage: StartPage): Tabs {
    var saved by rememberSaveable { mutableStateOf(Tab.HOME) }
    var started by rememberSaveable { mutableStateOf(false) }
    val tabs = remember(nav) { Tabs(nav, isTv, saved) { saved = it } }
    LaunchedEffect(tabs) {
        if (!started) {
            started = true
            tabs.choose(Tab.entries.first { it.page == startPage })
        }
        nav.currentBackStackEntryFlow.collect { tabs.follow(it.destination) }
    }
    return tabs
}
