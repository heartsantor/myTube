package io.github.heartsantor.mytube.ui.channel

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.remote.ChannelShelf
import io.github.heartsantor.mytube.data.remote.ChannelTab
import io.github.heartsantor.mytube.data.settings.ShortsPlace
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.VideoProgress
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.components.LocalEdgeToEdge
import io.github.heartsantor.mytube.ui.components.MediaGrid
import io.github.heartsantor.mytube.ui.components.Shelf
import io.github.heartsantor.mytube.ui.components.ShelfTitle
import io.github.heartsantor.mytube.ui.components.ShortsShelf
import io.github.heartsantor.mytube.ui.components.VideoCard
import io.github.heartsantor.mytube.ui.components.VideoRow
import io.github.heartsantor.mytube.ui.components.fullWidth
import io.github.heartsantor.mytube.ui.components.listEnd
import io.github.heartsantor.mytube.ui.components.remembersFocus
import io.github.heartsantor.mytube.ui.visible

/** What a channel wants its visitors to see first: one video, and rows with its playlists and what it likes. */
@Composable
fun ChannelHome(content: ChannelContent, grid: LazyGridState, hideShorts: Boolean, onTab: (ChannelTab) -> Unit) {
    val actions = LocalActions.current
    val list = content.home
    val state by list.state.collectAsStateWithLifecycle()
    val progress by LocalContainer.current.library.progress.collectAsStateWithLifecycle()
    val shelves = if (hideShorts) state.items.filter { it.tab != ChannelTab.SHORTS } else state.items
    val nothing = stringResource(R.string.nothing_here)

    MediaGrid(state = grid) {
        shelves.forEach { shelf ->
            fullWidth(shelf.key, bleed = true) {
                val onOpen = when {
                    shelf.playlistId != null -> ({ actions.openPlaylist(shelf.playlistId) })
                    shelf.tab != null -> ({ onTab(shelf.tab) })
                    else -> null
                }
                ShelfOfChannel(shelf, progress, onOpen)
            }
        }
        listEnd(state, shelves.isEmpty(), list::loadMore, nothing)
    }
}

@Composable
private fun ShelfOfChannel(shelf: ChannelShelf, progress: Map<String, VideoProgress>, onOpen: (() -> Unit)?) {
    val items = shelf.items.visible(ShortsPlace.CHANNELS)
    if (items.isEmpty()) return
    val title = shelf.title ?: return Column(Modifier.padding(top = 12.dp)) {
        items.filterIsInstance<Video>().forEach { Greeting(it, progress[it.id]) }
    }
    if (shelf.tab == ChannelTab.SHORTS) return ShortsShelf(items.filterIsInstance<Video>()) { ShelfTitle(title, onOpen) }

    Column(Modifier.padding(bottom = 8.dp)) {
        ShelfTitle(title, onOpen)
        Shelf(items, progress, shelf.key, queue = { items.filterIsInstance<Video>() })
    }
}

/** The video at the top, with its text beside it where there is room. */
@Composable
private fun Greeting(video: Video, progress: VideoProgress?) {
    val actions = LocalActions.current
    val play = { actions.play(video, listOf(video)) }
    val showMenu = { actions.showMenu(video, null) }
    val modifier = Modifier.remembersFocus(video.key)
    if (LocalEdgeToEdge.current) VideoCard(video, progress, play, showMenu, modifier, showAvatar = false)
    else VideoRow(video, progress, play, showMenu, modifier, pictureWidth = 320.dp)
}
