package io.github.heartsantor.mytube.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.NotificationsRoute
import io.github.heartsantor.mytube.ui.SearchRoute
import io.github.heartsantor.mytube.ui.SettingsRoute

/** Follows the list below: away with it when scrolling down, back with the first scroll up. */
@Stable
class BarScroll : NestedScrollConnection {
    /** -1 until it has been measured; 0 where there is no bar, as on a television. */
    var height by mutableIntStateOf(-1)

    /** 0 when the bar is fully visible, minus its height when it is gone. */
    var offset by mutableFloatStateOf(0f)
        private set

    /** How far the list is from its top. */
    private var scrolled = 0f

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        scrolled = if (available.y > 0) 0f else (scrolled - consumed.y).coerceAtLeast(0f)
        // Close to the top the bar belongs to the page; without it there would be a gap.
        offset = if (available.y > 0) 0f else (offset + consumed.y).coerceIn(-minOf(height.toFloat(), scrolled), 0f)
        return Offset.Zero
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        val target = if (offset > -height / 2f || scrolled < height) 0f else -height.toFloat()
        if (offset != target) animate(offset, target) { value, _ -> offset = value }
        return Velocity.Zero
    }

    /** For when the page shows something else and starts at the top again. */
    fun reset() {
        scrolled = 0f
        offset = 0f
    }
}

@Composable
fun rememberBarScroll(): BarScroll = remember { BarScroll() }

/**
 * A page with a [bar] that makes room while reading.
 *
 * @param content gets the height to leave free at the top of its list, as content padding
 */
@Composable
fun CollapsingPage(
    bar: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    scroll: BarScroll = rememberBarScroll(),
    content: @Composable (top: Dp) -> Unit,
) {
    Box(modifier.fillMaxSize().clipToBounds().nestedScroll(scroll)) {
        // Zero in the first frame would show the list at the wrong place for a moment.
        if (scroll.height >= 0) content(with(LocalDensity.current) { scroll.height.toDp() })
        Box(
            Modifier
                .fillMaxWidth()
                .graphicsLayer { translationY = scroll.offset }
                .background(MaterialTheme.colorScheme.background)
                .onSizeChanged { scroll.height = it.height },
        ) { bar() }
    }
}

/** The bar on top of the main pages. Without a [title] it shows the name of the app. */
@Composable
fun TopBar(
    title: String? = null,
    actions: @Composable RowScope.() -> Unit = {
        NotificationsButton()
        SearchButton()
    },
) {
    Row(Modifier.fillMaxWidth().height(52.dp).padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (title == null) {
            // The drawing keeps the wide margin of a launcher icon.
            Box(Modifier.size(30.dp), Alignment.Center) { Icon(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.requiredSize(54.dp), tint = MaterialTheme.colorScheme.primary) }
            Spacer(Modifier.width(6.dp))
        }
        Text(
            title ?: stringResource(R.string.app_name),
            Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            letterSpacing = if (title == null) (-0.5).sp else 0.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        IncognitoMark()
        actions()
    }
}

@Composable
fun SearchButton() {
    val actions = LocalActions.current
    IconButton({ actions.open(SearchRoute()) }) { Icon(Icons.Filled.Search, stringResource(R.string.nav_search)) }
}

@Composable
fun SettingsButton() {
    val actions = LocalActions.current
    IconButton({ actions.open(SettingsRoute()) }) { Icon(Icons.Outlined.Settings, stringResource(R.string.nav_settings)) }
}

@Composable
fun NotificationsButton() {
    val actions = LocalActions.current
    val notifications = LocalContainer.current.notifications
    val unseen by notifications.unseen.collectAsStateWithLifecycle(0)
    IconButton({ actions.open(NotificationsRoute) }) {
        BadgedBox({ if (unseen > 0) Badge { Text(if (unseen > 9) "9+" else unseen.toString()) } }) {
            Icon(Icons.Outlined.Notifications, stringResource(R.string.notifications))
        }
    }
}

/** Pull down to load again. On a TV the page needs another way, because nothing can be pulled there. */
@Composable
fun RefreshBox(refreshing: Boolean, onRefresh: () -> Unit, modifier: Modifier = Modifier, top: Dp = 0.dp, content: @Composable () -> Unit) {
    if (LocalIsTv.current) return Box(modifier) { content() }
    val state = rememberPullToRefreshState()
    PullToRefreshBox(
        refreshing, onRefresh, modifier, state,
        indicator = {
            PullToRefreshDefaults.Indicator(
                state, refreshing, Modifier.align(Alignment.TopCenter).padding(top = top),
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
    ) { content() }
}
