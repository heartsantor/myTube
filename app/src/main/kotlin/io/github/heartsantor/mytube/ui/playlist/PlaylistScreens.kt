package io.github.heartsantor.mytube.ui.playlist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.local.PlaylistEntity
import io.github.heartsantor.mytube.model.RemotePlaylist
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.MenuEntry
import io.github.heartsantor.mytube.ui.PagedList
import io.github.heartsantor.mytube.ui.components.ConfirmDialog
import io.github.heartsantor.mytube.ui.components.MediaGrid
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.PagedGrid
import io.github.heartsantor.mytube.ui.components.ScreenBar
import io.github.heartsantor.mytube.ui.components.TextDialog
import io.github.heartsantor.mytube.ui.components.fullWidth
import io.github.heartsantor.mytube.ui.components.mediaItems
import io.github.heartsantor.mytube.ui.components.playlistName
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class PlaylistViewModel(container: AppContainer, id: String) : ViewModel() {
    private val _playlist = MutableStateFlow<RemotePlaylist?>(null)
    val playlist = _playlist.asStateFlow()

    val videos = PagedList(viewModelScope, Video::key) {
        container.youTube.playlist(id).also { _playlist.value = it.playlist }.videos
    }
}

/** A playlist on YouTube. */
@Composable
fun PlaylistScreen(id: String, onBack: () -> Unit) {
    val container = LocalContainer.current
    val model = viewModel(key = id) { PlaylistViewModel(container, id) }
    val playlist by model.playlist.collectAsStateWithLifecycle()
    val state by model.videos.state.collectAsStateWithLifecycle()
    val progress by container.library.progress.collectAsStateWithLifecycle()
    val saved by remember(id) { container.library.isPlaylistSaved(id) }.collectAsStateWithLifecycle(false)
    val scope = rememberCoroutineScope()

    Column {
        ScreenBar(playlist?.title.orEmpty(), onBack) {
            playlist?.let { loaded ->
                IconButton({ scope.launch { container.library.setPlaylistSaved(loaded, !saved) } }) {
                    Icon(
                        if (saved) Icons.Filled.BookmarkAdded else Icons.Filled.BookmarkAdd,
                        stringResource(if (saved) R.string.saved else R.string.save_playlist),
                    )
                }
            }
        }
        PagedGrid(state, progress, model.videos::loadMore, asQueue = true, header = {
            playlist?.let { loaded ->
                fullWidth("header") { PlaylistHeader(loaded.videoCount.toInt(), loaded.channelName, state.items) }
            }
        })
    }
}

/** A playlist kept on this device. */
@Composable
fun LocalPlaylistScreen(id: Long, onBack: () -> Unit) {
    val library = LocalContainer.current.library
    val scope = rememberCoroutineScope()
    val playlists by library.playlists.collectAsStateWithLifecycle(emptyList())
    val videos by remember(id) { library.playlistVideos(id) }.collectAsStateWithLifecycle(null)
    val progress by library.progress.collectAsStateWithLifecycle()
    val playlist = playlists.find { it.id == id }
    val builtIn = id == PlaylistEntity.WATCH_LATER_ID || id == PlaylistEntity.FAVORITES_ID
    val removeLabel = stringResource(R.string.remove_from_playlist)
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    if (renaming && playlist != null) {
        TextDialog(stringResource(R.string.rename), stringResource(R.string.playlist_name), playlist.name, onDismiss = { renaming = false }) {
            scope.launch { library.renamePlaylist(id, it) }
        }
    }
    if (deleting && playlist != null) {
        ConfirmDialog(stringResource(R.string.delete_playlist_confirm, playlist.name), stringResource(R.string.delete), { deleting = false }) {
            scope.launch {
                library.deletePlaylist(id)
                onBack()
            }
        }
    }
    Column {
        ScreenBar(playlist?.let { playlistName(it) }.orEmpty(), onBack) {
            if (!builtIn) {
                IconButton({ renaming = true }) { Icon(Icons.Filled.Edit, stringResource(R.string.rename)) }
                IconButton({ deleting = true }) { Icon(Icons.Filled.Delete, stringResource(R.string.delete_playlist)) }
            }
        }
        val loaded = videos ?: return@Column
        MediaGrid {
            if (loaded.isEmpty()) {
                fullWidth("empty") { MessageBox(stringResource(R.string.nothing_here)) }
            } else {
                fullWidth("header") { PlaylistHeader(loaded.size, "", loaded) }
            }
            mediaItems(loaded, progress, asQueue = true) { video ->
                MenuEntry(removeLabel) { scope.launch { library.removeFromPlaylist(id, video.id) } }
            }
        }
    }
}

@Composable
private fun PlaylistHeader(count: Int, owner: String, videos: List<Video>) {
    val actions = LocalActions.current
    Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val size = if (count >= 0) pluralStringResource(R.plurals.video_count, count, count) else ""
        Text(
            listOf(owner, size).filter { it.isNotEmpty() }.joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button({ videos.firstOrNull()?.let { actions.play(it, videos) } }, enabled = videos.isNotEmpty()) {
                Icon(Icons.Filled.PlayArrow, null)
                Text(stringResource(R.string.play_all), Modifier.padding(start = 6.dp))
            }
            FilledTonalButton({ videos.shuffled().let { actions.play(it.first(), it) } }, enabled = videos.isNotEmpty()) {
                Icon(Icons.Filled.Shuffle, null)
                Text(stringResource(R.string.shuffle), Modifier.padding(start = 6.dp))
            }
        }
    }
}
