package io.github.heartsantor.mytube.ui.player

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.MediaItemRef
import io.github.heartsantor.mytube.model.RemotePlaylist
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.VideoProgress
import io.github.heartsantor.mytube.player.PlaybackState
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.PagedState
import io.github.heartsantor.mytube.ui.components.ChannelRow
import io.github.heartsantor.mytube.ui.components.LoadingBox
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.PillRow
import io.github.heartsantor.mytube.ui.components.PlaylistRow
import io.github.heartsantor.mytube.ui.components.SectionTitle
import io.github.heartsantor.mytube.ui.components.VideoRow
import io.github.heartsantor.mytube.ui.components.startsFocus
import io.github.heartsantor.mytube.ui.visible

/** What a tap on a suggestion next to the video does. Shorts open in their own player. */
@Composable
internal fun rememberPlaySuggestion(): (Video) -> Unit {
    val playback = LocalContainer.current.playback
    val actions = LocalActions.current
    return remember(playback, actions) {
        { if (it.isShort) actions.play(it, listOf(it)) else playback.playBeforeQueue(it) }
    }
}

@Composable
internal fun RelatedPills(lists: RelatedLists, modifier: Modifier = Modifier) {
    PillRow(
        RelatedFilter.entries,
        lists.filter,
        { stringResource(if (it == RelatedFilter.ALL) R.string.filter_all else R.string.watch_from_channel) },
        { lists.filter = it },
        modifier,
    )
}

/**
 * Related videos in the compact form, for the narrow places beside a video.
 *
 * @param onPlay called after another video has been started
 */
@Composable
internal fun RelatedRows(
    state: PlaybackState,
    page: VideoPage,
    modifier: Modifier = Modifier,
    frame: PanelFrame? = null,
    onPlay: () -> Unit = {},
) {
    val container = LocalContainer.current
    val actions = LocalActions.current
    val play = rememberPlaySuggestion()
    val progress by container.library.progress.collectAsStateWithLifecycle()
    val details = state.details
    if (details == null) {
        when {
            state.isLoadingDetails -> LoadingBox(modifier)
            frame != null -> MessageBox(stringResource(R.string.nothing_here))
            else -> {
                val others = rememberForYou().visible()
                LazyColumn(modifier, contentPadding = PaddingValues(bottom = 24.dp)) {
                    if (others.isNotEmpty()) item("title", contentType = "title") { SectionTitle(stringResource(R.string.for_you)) }
                    items(others, key = { it.id }, contentType = { "video" }) { RelatedRow(it, progress[it.id], { play(it) }) }
                }
            }
        }
        return
    }
    val channelId = state.video?.channelId.orEmpty()
    val related = page.related.shown(details, channelId)
    val paged = related.collect()
    val items = paged.items.visible()
    val list = rememberListState(page.place("related${page.related.filter}"))
    val stopped = loadAhead(list, related, paged, items.size)
    val pills = if (channelId.isEmpty()) 0 else 1
    val firstShown = remember(list) { (list.firstVisibleItemIndex - pills).coerceAtLeast(0) }
    LazyColumn(modifier, list, contentPadding = PaddingValues(bottom = 24.dp)) {
        if (pills > 0) item("pills", contentType = "pills") { RelatedPills(page.related) }
        itemsIndexed(items, key = { _, item -> item.key }, contentType = { _, item -> item::class }) { i, item ->
            val focus = Modifier.startsFocus(frame != null && i == firstShown)
            when (item) {
                is Video -> RelatedRow(item, progress[item.id], { play(item); onPlay() }, focus)
                is RemotePlaylist -> PlaylistRow(item.title, item.thumbnail, item.videoCount, item.channelName, { actions.openPlaylist(item.id) }, focus)
                is Channel -> ChannelRow(item, { actions.openChannel(item.id) }, focus)
            }
        }
        item("end", contentType = "end") { RelatedEnd(items, paged, stopped, related::loadMore) }
    }
}

@Composable
private fun RelatedRow(video: Video, progress: VideoProgress?, onPlay: () -> Unit, modifier: Modifier = Modifier) {
    val actions = LocalActions.current
    VideoRow(video, progress, onPlay, onMenu = { actions.showMenu(video, null) }, modifier, pictureWidth = 140.dp)
}

/** @param items those of [paged] the user wants to see */
@Composable
internal fun RelatedEnd(items: List<MediaItemRef>, paged: PagedState<MediaItemRef>, stopped: Boolean, onLoadMore: () -> Unit) {
    val nothing = items.isEmpty() && !paged.loading && !paged.hasMore && paged.error == null
    if (nothing) MessageBox(stringResource(R.string.nothing_here)) else PagedEnd(paged, stopped, onLoadMore)
}
