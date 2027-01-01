package io.github.heartsantor.mytube.ui.channel

import androidx.annotation.StringRes
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.remote.ChannelTab
import io.github.heartsantor.mytube.ui.components.focusFrame

/** @param list null for what is not a list of things to open */
enum class PageTab(@StringRes val label: Int, val list: ChannelTab?) {
    HOME(R.string.nav_home, null),
    VIDEOS(R.string.filter_videos, ChannelTab.VIDEOS),
    SHORTS(R.string.nav_shorts, ChannelTab.SHORTS),
    LIVE(R.string.tab_live, ChannelTab.LIVE),
    RELEASES(R.string.channel_page_releases, ChannelTab.RELEASES),
    PODCASTS(R.string.channel_page_podcasts, ChannelTab.PODCASTS),
    COURSES(R.string.channel_page_courses, ChannelTab.COURSES),
    PLAYLISTS(R.string.playlists, ChannelTab.PLAYLISTS),
    POSTS(R.string.channel_page_posts, null),
}

/** The tab a link leads to by the last part of its address. */
internal fun pageTab(path: String?): PageTab? = when (path) {
    null -> null
    "featured" -> PageTab.HOME
    "posts", "community" -> PageTab.POSTS
    else -> PageTab.entries.find { it.list?.path == path }
}

internal fun pageTabs(lists: List<ChannelTab>, hasHome: Boolean, hasPosts: Boolean, hideShorts: Boolean): List<PageTab> = PageTab.entries.filter {
    when (it) {
        PageTab.HOME -> hasHome
        PageTab.POSTS -> hasPosts
        PageTab.SHORTS -> ChannelTab.SHORTS in lists && !hideShorts
        else -> it.list in lists
    }
}

@Composable
fun ChannelTabRow(tabs: List<PageTab>, selected: PageTab, onSelect: (PageTab) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    SecondaryScrollableTabRow(
        selectedTabIndex = tabs.indexOf(selected),
        modifier = modifier.fillMaxWidth(),
        containerColor = colors.background,
        contentColor = colors.onSurface,
        edgePadding = 4.dp,
        divider = { HorizontalDivider(color = colors.outlineVariant) },
        minTabWidth = 0.dp,
    ) {
        tabs.forEach { tab ->
            val interaction = remember { MutableInteractionSource() }
            Tab(
                tab == selected,
                { onSelect(tab) },
                Modifier.focusFrame(interaction, RoundedCornerShape(8.dp)),
                text = { Text(stringResource(tab.label), style = MaterialTheme.typography.labelLarge, maxLines = 1) },
                selectedContentColor = colors.onSurface,
                unselectedContentColor = colors.onSurfaceVariant,
                interactionSource = interaction,
            )
        }
    }
}
