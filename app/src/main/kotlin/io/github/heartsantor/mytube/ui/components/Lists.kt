package io.github.heartsantor.mytube.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.MediaItemRef
import io.github.heartsantor.mytube.model.RemotePlaylist
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.VideoProgress
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.MenuEntry
import io.github.heartsantor.mytube.ui.PagedState
import io.github.heartsantor.mytube.ui.visible
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

val ScreenPadding = 16.dp

/** A grid that fits one column on a phone and as many as look good on anything wider. */
@Composable
fun MediaGrid(
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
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
    FocusRestorer {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(250.dp),
            state = state,
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = ScreenPadding, end = ScreenPadding, top = 8.dp, bottom = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

fun LazyGridScope.fullWidth(key: Any? = null, content: @Composable () -> Unit) =
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

/** Cards for anything YouTube returns. Playing one queues the videos around it if [asQueue] is set. */
fun LazyGridScope.mediaItems(
    items: List<MediaItemRef>,
    progress: Map<String, VideoProgress>,
    asQueue: Boolean = false,
    menuExtra: ((Video) -> MenuEntry)? = null,
) {
    items(items, key = { it.key }, contentType = { it::class }) { item ->
        val actions = LocalActions.current
        val modifier = Modifier.remembersFocus(item.key)
        when (item) {
            is Video -> VideoCard(
                video = item,
                progress = progress[item.id],
                onClick = {
                    actions.play(item, if (asQueue) items.filterIsInstance<Video>() else listOf(item))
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
    emptyText: String = stringResource(R.string.nothing_here),
    asQueue: Boolean = false,
    header: (LazyGridScope.() -> Unit)? = null,
) {
    val items = state.items.visible()
    MediaGrid(modifier, gridState, onEndReached = { if (state.error == null) onLoadMore() }) {
        header?.invoke(this)
        mediaItems(items, progress, asQueue)
        when {
            state.loading -> fullWidth("loading") { LoadingBox() }
            state.error != null -> fullWidth("error") {
                MessageBox(stringResource(R.string.load_failed), stringResource(R.string.try_again), onLoadMore)
            }
            items.isEmpty() && !state.hasMore -> fullWidth("empty") { MessageBox(emptyText) }
        }
    }
}

@Composable
fun LoadingBox(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun MessageBox(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(
        Modifier.fillMaxWidth().padding(40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (action != null) Button(onAction) { Text(action) }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.padding(top = 16.dp, bottom = 8.dp),
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
}
