package io.github.heartsantor.mytube.ui.playlist

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalPlaylistRoute
import io.github.heartsantor.mytube.ui.components.FilterPill
import io.github.heartsantor.mytube.ui.components.MediaGrid
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.PillRow
import io.github.heartsantor.mytube.ui.components.PlaylistRow
import io.github.heartsantor.mytube.ui.components.RoundIconButton
import io.github.heartsantor.mytube.ui.components.ScreenBar
import io.github.heartsantor.mytube.ui.components.TextDialog
import io.github.heartsantor.mytube.ui.components.fullWidth
import io.github.heartsantor.mytube.ui.components.remembersFocus
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

/** With fewer lists than this, filters and sorting would only be in the way. */
private const val ENOUGH_TO_SORT = 6

class PlaylistsViewModel(container: AppContainer) : ViewModel() {
    /** Null while loading. */
    val playlists = container.library.playlistEntries().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** All playlists, behind "View all" on the page "You". */
@Composable
fun PlaylistsScreen() {
    val container = LocalContainer.current
    val actions = LocalActions.current
    val model = viewModel { PlaylistsViewModel(container) }
    val playlists = model.playlists.collectAsStateWithLifecycle().value
    var creating by remember { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf(PlaylistFilter.ALL) }
    var byTitle by rememberSaveable { mutableStateOf(false) }

    if (creating) NewPlaylistDialog { creating = false }
    Column {
        ScreenBar(stringResource(R.string.playlists)) {
            RoundIconButton(Icons.Filled.Add, stringResource(R.string.new_playlist), { creating = true })
        }
        if (playlists == null) return@Column
        val kinds = remember(playlists) { listOf(PlaylistFilter.ALL) + playlists.map { it.kind }.distinct().sorted() }
        val sortable = playlists.size >= ENOUGH_TO_SORT
        val shown = remember(playlists, filter, byTitle, sortable) {
            val chosen = if (!sortable || filter !in kinds) playlists else playlists.filter { filter == PlaylistFilter.ALL || it.kind == filter }
            if (sortable && byTitle) chosen.byTitle() else chosen
        }
        MediaGrid(state = rememberLazyGridState(), minColumnWidth = 400.dp) {
            if (sortable) {
                fullWidth("filters", bleed = true) {
                    PillRow(if (kinds.size > 2) kinds else emptyList(), filter, { stringResource(it.label) }, { filter = it }) {
                        FilterPill(
                            stringResource(if (byTitle) R.string.sort_title else R.string.sort_recent),
                            false,
                            { byTitle = !byTitle },
                            icon = Icons.AutoMirrored.Filled.Sort,
                            role = Role.Button,
                        )
                    }
                }
            }
            items(shown, key = { it.key }) { playlist ->
                PlaylistRow(
                    playlist.name(), playlist.thumbnail, playlist.count, playlist.owner,
                    { actions.open(playlist.route) },
                    Modifier.remembersFocus(playlist.key),
                )
            }
            if (playlists.isEmpty()) {
                fullWidth("empty") { MessageBox(stringResource(R.string.playlists_empty), stringResource(R.string.new_playlist)) { creating = true } }
            }
        }
    }
}

/** Opens the new list, where the next step is offered. */
@Composable
fun NewPlaylistDialog(onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val actions = LocalActions.current
    TextDialog(stringResource(R.string.new_playlist), stringResource(R.string.playlist_name), onDismiss = onDismiss) { name ->
        container.launch { actions.open(LocalPlaylistRoute(library.createPlaylist(name))) }
    }
}
