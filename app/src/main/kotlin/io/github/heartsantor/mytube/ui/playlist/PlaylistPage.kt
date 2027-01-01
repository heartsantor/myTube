package io.github.heartsantor.mytube.ui.playlist

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Precision
import io.github.heartsantor.mytube.ui.components.FocusRestorer
import io.github.heartsantor.mytube.ui.components.ScreenBar
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

private val BarHeight = 56.dp

/**
 * The frame of every page with a list of videos to play one after the other. Its [header] is the top of
 * the list on a phone; where there is room, it stands beside the list.
 *
 * @param cover gives the header its color
 * @param modeBar takes the place of the usual bar, for example while searching
 * @param showHeader false when the list itself matters more, at least where the header would push it down
 */
@Composable
fun PlaylistPage(
    title: String,
    cover: String?,
    list: LazyListState,
    header: @Composable (wide: Boolean) -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    modeBar: (@Composable () -> Unit)? = null,
    showHeader: Boolean = true,
    onEndReached: () -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    OnEndReached(list, onEndReached)
    FocusRestorer {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxWidth >= 720.dp) {
                Column {
                    if (modeBar != null) modeBar() else ScreenBar("", actions = actions)
                    Row {
                        Box(Modifier.width(320.dp).fillMaxHeight()) {
                            SoftPicture(cover, Modifier.matchParentSize())
                            Column(Modifier.verticalScroll(rememberScrollState())) { header(true) }
                        }
                        LazyColumn(Modifier.weight(1f), list, PaddingValues(bottom = 32.dp), content = content)
                    }
                }
            } else {
                LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(top = if (showHeader) 0.dp else BarHeight, bottom = 32.dp)) {
                    if (showHeader) {
                        item("header", contentType = "header") {
                            Box {
                                SoftPicture(cover, Modifier.matchParentSize())
                                Column(Modifier.padding(top = BarHeight)) { header(false) }
                            }
                        }
                    }
                    content()
                }
                CollapsingBar(title, list, collapsed = modeBar != null || !showHeader) { titleInBar ->
                    if (modeBar != null) modeBar() else ScreenBar(titleInBar, actions = actions)
                }
            }
        }
    }
}

/** Lies over the header without covering its color, and becomes a normal bar with the title further down. */
@Composable
private fun CollapsingBar(title: String, list: LazyListState, collapsed: Boolean, bar: @Composable (title: String) -> Unit) {
    val density = LocalDensity.current
    val background = MaterialTheme.colorScheme.background
    val titleGone by remember(list, density) {
        derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > with(density) { 240.dp.toPx() } }
    }
    Box(
        Modifier
            .drawBehind {
                val covered = if (collapsed || list.firstVisibleItemIndex > 0) 1f else list.firstVisibleItemScrollOffset / 160.dp.toPx()
                drawRect(background, alpha = covered.coerceAtMost(1f))
            }
            // Drawn last, but still the first thing on the page for a screen reader.
            .semantics { isTraversalGroup = true; traversalIndex = -1f },
    ) { bar(if (titleGone || collapsed) title else "") }
}

/** The picture loaded so small that stretching it leaves only its colors, which fade into the page. */
@Composable
private fun SoftPicture(url: String?, modifier: Modifier) {
    val context = LocalContext.current
    val background = MaterialTheme.colorScheme.background
    val request = remember(url, context) {
        ImageRequest.Builder(context).data(url).size(24).precision(Precision.EXACT)
            // Otherwise the large picture of the same address would be taken from memory, or replaced there.
            .memoryCacheKey("$url#soft").build()
    }
    AsyncImage(
        request,
        contentDescription = null,
        modifier.drawWithContent {
            drawContent()
            drawRect(Brush.verticalGradient(0f to background, 0.35f to background.copy(alpha = 0.5f), 1f to background))
        },
        contentScale = ContentScale.Crop,
    )
}

@Composable
private fun OnEndReached(list: LazyListState, action: () -> Unit) {
    val current by rememberUpdatedState(action)
    LaunchedEffect(list) {
        snapshotFlow {
            val info = list.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            // The count is part of the value, so a page that brought nothing new still triggers the next.
            (last >= info.totalItemsCount - 8) to info.totalItemsCount
        }.distinctUntilChanged().filter { it.first && it.second > 0 }.collect { current() }
    }
}
