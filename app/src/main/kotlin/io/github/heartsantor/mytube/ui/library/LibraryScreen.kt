package io.github.heartsantor.mytube.ui.library

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.MediaGrid
import io.github.heartsantor.mytube.ui.components.PlaylistCard
import io.github.heartsantor.mytube.ui.components.SectionTitle
import io.github.heartsantor.mytube.ui.components.TextDialog
import io.github.heartsantor.mytube.ui.components.fullWidth
import io.github.heartsantor.mytube.ui.components.playlistName
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(onOpenHistory: () -> Unit, onOpenLocalPlaylist: (Long) -> Unit) {
    val library = LocalContainer.current.library
    val actions = LocalActions.current
    val scope = rememberCoroutineScope()
    val playlists by library.playlists.collectAsStateWithLifecycle(emptyList())
    val saved by library.savedPlaylists.collectAsStateWithLifecycle(emptyList())
    var creating by remember { mutableStateOf(false) }

    if (creating) {
        TextDialog(stringResource(R.string.new_playlist), stringResource(R.string.playlist_name), onDismiss = { creating = false }) {
            scope.launch { library.createPlaylist(it) }
        }
    }
    MediaGrid {
        fullWidth("history") { ChoiceRow(stringResource(R.string.history), onOpenHistory, icon = Icons.Filled.History) }
        fullWidth("own") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SectionTitle(stringResource(R.string.your_playlists), Modifier.weight(1f))
                TextButton({ creating = true }) {
                    Icon(Icons.Filled.Add, null)
                    Text(stringResource(R.string.new_playlist))
                }
            }
        }
        items(playlists, key = { it.id }) {
            PlaylistCard(playlistName(it), it.thumbnail, it.videoCount.toLong(), "", { onOpenLocalPlaylist(it.id) })
        }
        if (saved.isNotEmpty()) {
            fullWidth("saved") { SectionTitle(stringResource(R.string.saved_playlists)) }
            items(saved, key = { it.key }) { PlaylistCard(it, { actions.openPlaylist(it.id) }) }
        }
    }
}
