package io.github.heartsantor.mytube.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.ScrollableState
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.MediaItemRef
import io.github.heartsantor.mytube.model.RemotePlaylist
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.VideoProgress
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.MenuEntry
import io.github.heartsantor.mytube.ui.PagedState
import io.github.heartsantor.mytube.ui.visible
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

val ScreenPadding = 16.dp

/** One column from edge to edge on a phone, and as many columns as look good on anything wider. */
@Composable
fun MediaGrid(
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
    /** Left free for a bar that lies over the list. */
    top: Dp = 0.dp,
    /** Rows with the picture beside the text need more width than cards. */
    minColumnWidth: Dp = 250.dp,
    onEndReached: () -> Unit = {},
    content: LazyGridScope.() -> Unit,
) {
    val loadMore by rememberUpdatedState(onEndReached)
    LaunchedEffect(state) {
        snapshotFlow {
            val info = state.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            // The count is part of the value, so a page that brought nothing new still triggers the next.
            (last >= info.totalItemsCount - 8) to info.totalItemsCount
        }.distinctUntilChanged().filter { it.first && it.second > 0 }.collect { loadMore() }
    }
    val edgeToEdge = !LocalIsTv.current && LocalConfiguration.current.screenWidthDp < 600
    val side = if (edgeToEdge) 0.dp else ScreenPadding
    CompositionLocalProvider(LocalEdgeToEdge provides edgeToEdge, LocalMovingCard provides rememberMovingCard(state)) {
        FocusRestorer {
            LazyVerticalGrid(
                columns = if (edgeToEdge) GridCells.Fixed(1) else GridCells.Adaptive(minColumnWidth),
                state = state,
                modifier = modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = side, top = top, end = side, bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(if (edgeToEdge) 0.dp else 12.dp),
                content = content,
            )
        }
    }
}

/**
 * A list holds on to the row that was its first when something appears above it. Somebody at the top would
 * never notice what is new there, so for them this calls [toTop] as soon as the [first] entry is another one.
 */
@Composable
fun StayAtTop(first: Any?, list: ScrollableState, toTop: () -> Unit) {
    var last by remember { mutableStateOf(first) }
    // Before the next layout, when the list still says where it was.
    SideEffect {
        if (first != last && !list.canScrollBackward) toTop()
        last = first
    }
}

/** For a row that moves sideways: on a phone it begins at the edge of the screen, in a grid the list keeps away from it already. */
@Composable
fun shelfPadding(): Dp = if (LocalEdgeToEdge.current) ScreenPadding else 0.dp

/** @param bleed lets the content reach the edges of a phone's screen */
fun LazyGridScope.fullWidth(key: Any? = null, bleed: Boolean = false, content: @Composable () -> Unit) =
    item(key = key, span = { GridItemSpan(maxLineSpan) }) {
        if (bleed || !LocalEdgeToEdge.current) content() else Box(Modifier.padding(horizontal = ScreenPadding)) { content() }
    }

/**
 * Cards for anything YouTube returns. Playing one queues the videos around it if [asQueue] is set.
 *
 * @param onPlay replaces what a tap on a video does
 */
fun LazyGridScope.mediaItems(
    items: List<MediaItemRef>,
    progress: Map<String, VideoProgress>,
    asQueue: Boolean = false,
    menuExtra: ((Video) -> MenuEntry)? = null,
    onPlay: ((Video) -> Unit)? = null,
) {
    items(items, key = { it.key }, contentType = { it::class }) { item ->
        val actions = LocalActions.current
        val modifier = Modifier.remembersFocus(item.key)
        when (item) {
            is Video -> VideoCard(
                video = item,
                progress = progress[item.id],
                onClick = {
                    if (onPlay != null) onPlay(item) else actions.play(item, if (asQueue) items.filterIsInstance<Video>() else listOf(item))
                },
                onMenu = { actions.showMenu(item, menuExtra?.invoke(item)) },
                modifier = modifier,
            )
            is Channel -> ChannelCard(item, onClick = { actions.openChannel(item.id) }, modifier)
            is RemotePlaylist -> PlaylistCard(item, onClick = { actions.openPlaylist(item.id) }, modifier)
        }
    }
}

/** A whole paged list, including its loading, error and empty states. */
@Composable
fun PagedGrid(
    state: PagedState<out MediaItemRef>,
    progress: Map<String, VideoProgress>,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
    gridState: LazyGridState = rememberLazyGridState(),
    top: Dp = 0.dp,
    emptyText: String = stringResource(R.string.nothing_here),
    asQueue: Boolean = false,
    header: (LazyGridScope.() -> Unit)? = null,
) {
    val items = state.items.visible()
    MediaGrid(modifier, gridState, top, onEndReached = { if (state.error == null && items.isNotEmpty()) onLoadMore() }) {
        header?.invoke(this)
        mediaItems(items, progress, asQueue)
        listEnd(state, items.isEmpty(), onLoadMore, emptyText)
    }
}

/**
 * What stands below the cards of a paged list: that more is coming, that loading failed, or that there is nothing.
 *
 * @param isEmpty no card is shown, which can also be because the user has hidden them all
 * @param skeletons false where the list does not consist of large video cards
 */
fun LazyGridScope.listEnd(
    state: PagedState<*>,
    isEmpty: Boolean,
    onLoadMore: () -> Unit,
    emptyText: String,
    skeletons: Boolean = true,
) {
    when {
        state.loading && isEmpty && skeletons -> items(6, key = { "skeleton$it" }, contentType = { "skeleton" }) { VideoCardSkeleton() }
        state.loading -> fullWidth("loading") { LoadingBox() }
        state.error != null -> fullWidth("error") { LoadFailed(state.error, onLoadMore) }
        // Everything so far is hidden. Going on without being asked could take many requests and find nothing.
        isEmpty && state.hasMore -> fullWidth("hidden") { MessageBox(emptyText, stringResource(R.string.list_show_more), onLoadMore) }
        isEmpty -> fullWidth("empty") { MessageBox(emptyText) }
    }
}

/** Takes the place of a card that is still loading, so the page does not jump when it arrives. */
@Composable
fun VideoCardSkeleton(modifier: Modifier = Modifier) {
    val edgeToEdge = LocalEdgeToEdge.current
    val color = MaterialTheme.colorScheme.surfaceVariant
    Column(modifier) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(if (edgeToEdge) RectangleShape else CardShape).background(color))
        Row(Modifier.padding(start = if (edgeToEdge) 12.dp else 4.dp, top = 12.dp, bottom = 20.dp), Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(color))
            Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
                Box(Modifier.fillMaxWidth(0.85f).height(14.dp).clip(RoundedCornerShape(4.dp)).background(color))
                Box(Modifier.fillMaxWidth(0.55f).height(12.dp).clip(RoundedCornerShape(4.dp)).background(color))
            }
        }
    }
}

@Composable
fun LoadingBox(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun MessageBox(text: String, action: String? = null, onAction: () -> Unit = {}) = MessageBox(null, text, action, onAction)

@Composable
fun MessageBox(icon: ImageVector?, text: String, action: String?, onAction: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(40.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (action != null) TonalButton(action, onAction)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.padding(top = 16.dp, bottom = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
}
