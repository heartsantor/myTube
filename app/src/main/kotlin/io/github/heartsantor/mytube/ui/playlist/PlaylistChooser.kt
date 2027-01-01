package io.github.heartsantor.mytube.ui.playlist

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.local.PlaylistEntity
import io.github.heartsantor.mytube.data.local.PlaylistSummary
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.components.AppSheet
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.TextDialog
import io.github.heartsantor.mytube.ui.components.playlistName
import kotlinx.coroutines.flow.first

/** Adds several [videos] at once to a playlist the user chooses or creates. */
@Composable
fun PlaylistChooser(videos: List<Video>, onDismiss: () -> Unit, onSaved: () -> Unit, except: Long? = null) {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val playlists by container.library.playlists.collectAsStateWithLifecycle(emptyList())
    var creating by remember { mutableStateOf(false) }

    fun save(name: String, existing: Long?) {
        container.launch {
            val id = existing ?: library.createPlaylist(name)
            val present = library.playlistItems(id).first().mapTo(HashSet()) { it.videoId }
            val added = videos.filter { it.id !in present }
            if (added.isEmpty()) return@launch messages.show(resources.getString(R.string.already_in_playlist, name))
            library.addToPlaylist(id, added)
            messages.show(
                resources.getQuantityString(R.plurals.videos_saved_to, added.size, added.size, name),
                resources.getString(R.string.undo),
            ) {
                container.launch {
                    if (existing == null) library.deletePlaylist(id)
                    else library.removeFromPlaylist(id, *added.map(Video::id).toTypedArray())
                }
            }
        }
        onDismiss()
        onSaved()
    }

    if (creating) {
        TextDialog(stringResource(R.string.new_playlist), stringResource(R.string.playlist_name), onDismiss = { creating = false }) { save(it, null) }
    }
    AppSheet(onDismiss, pluralStringResource(R.plurals.save_videos_to, videos.size, videos.size)) {
        ChoiceRow(stringResource(R.string.new_playlist), { creating = true }, icon = Icons.Filled.Add)
        playlists.filter { it.id != except }
            .sortedWith(compareBy<PlaylistSummary> { it.id != PlaylistEntity.WATCH_LATER_ID }.thenByDescending { it.usedAt })
            .forEach { playlist ->
                val name = playlistName(playlist)
                ChoiceRow(
                    name,
                    { save(name, playlist.id) },
                    icon = if (playlist.id == PlaylistEntity.WATCH_LATER_ID) Icons.Outlined.WatchLater else Icons.AutoMirrored.Filled.PlaylistPlay,
                    detail = pluralStringResource(R.plurals.video_count, playlist.videoCount, playlist.videoCount),
                )
            }
    }
}
