package io.github.heartsantor.mytube.ui.playlist

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.HideImage
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.RemoveDone
import androidx.compose.material.icons.outlined.Share
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.local.PlaylistEntity
import io.github.heartsantor.mytube.data.local.PlaylistSort
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.isWatched
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.MenuEntry
import io.github.heartsantor.mytube.ui.SearchRoute
import io.github.heartsantor.mytube.ui.components.AppSheet
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.ConfirmDialog
import io.github.heartsantor.mytube.ui.components.FilterPill
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.PillRow
import io.github.heartsantor.mytube.ui.components.RoundIconButton
import io.github.heartsantor.mytube.ui.components.ScreenBar
import io.github.heartsantor.mytube.ui.components.SwipeToRemove
import io.github.heartsantor.mytube.ui.components.VideoMenu
import io.github.heartsantor.mytube.ui.components.VideoRow
import io.github.heartsantor.mytube.ui.components.playlistName
import io.github.heartsantor.mytube.ui.components.remembersFocus

/** From here on finding a video by looking takes longer than typing. */
const val ENOUGH_TO_SEARCH = 9

private enum class Sheet { SORT, SHARE, MORE, EDIT, DELETE }

/** A playlist kept on this device. */
@Composable
fun LocalPlaylistScreen(id: Long) {
    val container = LocalContainer.current
    val actions = LocalActions.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val isTv = LocalIsTv.current
    val model = viewModel(key = "playlist$id") { LocalPlaylistViewModel(container, id) }
    val state = model.state.collectAsStateWithLifecycle().value ?: return
    val playlist = state.playlist ?: return Column {
        ScreenBar("")
        MessageBox(stringResource(R.string.playlist_gone))
    }
    val progress by container.library.progress.collectAsStateWithLifecycle()
    val playing = playingVideoId()
    val name = playlistName(playlist)
    val query = model.query
    val selection = model.selection
    val rows = model.arranged ?: state.shown
    // Also those that a filter hides at the moment.
    val chosen = state.videos.filter { it.id in selection }
    val cover = (state.videos.find { it.id == playlist.cover } ?: state.videos.firstOrNull())?.thumbnail
    val own = id != PlaylistEntity.WATCH_LATER_ID && id != PlaylistEntity.FAVORITES_ID
    val arrangeable = playlist.sort == PlaylistSort.MANUAL && state.filter == VideoFilter.ALL && query == null && rows.size > 1
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var menuFor by remember { mutableStateOf<Video?>(null) }

    val list = rememberLazyListState()
    val reorder = rememberReorderState(list, model::move, model::saveOrder)
    OnNewResults(state.query) { list.requestScrollToItem(0) }

    fun undoable(text: String): (() -> Unit) -> Unit = { undo -> messages.show(text, resources.getString(R.string.undo), undo) }

    fun remove(videos: List<Video>) =
        model.remove(videos, undoable(resources.getQuantityString(R.plurals.videos_removed_from, videos.size, videos.size, name)))

    val watched = remember(state.videos, progress) { state.videos.filter { progress[it.id].isWatched } }
    val selectable = !isTv && state.videos.isNotEmpty()
    when (sheet) {
        Sheet.SORT -> SortSheet(playlist.sort, { sheet = null }, model::sortBy)
        Sheet.SHARE -> ShareSheet(name, state.videos) { sheet = null }
        Sheet.EDIT -> PlaylistDialog(playlist.name, playlist.description, { sheet = null }, model::describe)
        Sheet.DELETE -> ConfirmDialog(stringResource(R.string.delete_playlist_confirm, name), stringResource(R.string.delete), { sheet = null }) {
            actions.back()
            model.delete()
            // Also takes the place of an "Undo" that would put a video back into this list.
            messages.show(resources.getString(R.string.playlist_deleted, name))
        }
        Sheet.MORE -> AppSheet({ sheet = null }, name) {
            if (selectable) {
                ChoiceRow(stringResource(R.string.select_videos), { sheet = null; selection.start() }, icon = Icons.Outlined.Checklist)
            }
            if (watched.isNotEmpty()) {
                ChoiceRow(
                    stringResource(R.string.remove_watched),
                    { sheet = null; remove(watched) },
                    icon = Icons.Outlined.RemoveDone,
                    detail = pluralStringResource(R.plurals.seen_to_the_end, watched.size, watched.size),
                )
            }
            if (own) ChoiceRow(stringResource(R.string.delete_playlist), { sheet = Sheet.DELETE }, icon = Icons.Outlined.Delete)
        }
        null -> {}
    }
    menuFor?.let { video ->
        val entries = buildList {
            add(MenuEntry(resources.getString(R.string.remove_from_playlist), Icons.Outlined.RemoveCircleOutline) { remove(listOf(video)) })
            if (arrangeable) {
                addAll(moveEntries(state.videos.indexOfFirst { it.id == video.id }, state.videos.lastIndex, resources) { to ->
                    model.moveTo(video, to, undoable(resources.getString(R.string.moved)))
                })
            }
            if (video.id == playlist.cover) {
                add(MenuEntry(resources.getString(R.string.cover_remove), Icons.Outlined.HideImage) {
                    model.setCover(null, undoable(resources.getString(R.string.cover_changed)))
                })
            } else {
                add(MenuEntry(resources.getString(R.string.cover_use), Icons.Outlined.Image) {
                    model.setCover(video.id, undoable(resources.getString(R.string.cover_changed)))
                })
            }
            if (!isTv) add(MenuEntry(resources.getString(R.string.select_videos), Icons.Outlined.Checklist) { selection.start(video.id) })
        }
        VideoMenu(video, entries, own = true) { menuFor = null }
    }

    Column {
        Box(Modifier.weight(1f)) {
            PlaylistPage(
                title = name,
                cover = cover,
                list = list,
                header = { wide ->
                    PlaylistHeader(
                        name, cover, wide,
                        details = playlistDetails(state.videos.size, state.videos.sumOf { it.durationSec }),
                        onPlay = if (rows.isEmpty()) null else { { actions.play(rows.first(), rows) } },
                        onShuffle = { rows.shuffled().let { actions.play(it.first(), it) } },
                        description = playlist.description,
                    ) {
                        RoundButton(Icons.Filled.Add, stringResource(R.string.add_videos), { actions.open(SearchRoute()) })
                        if (own) RoundButton(Icons.Outlined.Edit, stringResource(R.string.playlist_edit), { sheet = Sheet.EDIT })
                        if (!isTv && state.videos.isNotEmpty()) RoundButton(Icons.Outlined.Share, stringResource(R.string.share), { sheet = Sheet.SHARE })
                        if (own || selectable || watched.isNotEmpty()) {
                            RoundButton(Icons.Filled.MoreVert, stringResource(R.string.more_options), { sheet = Sheet.MORE })
                        }
                    }
                },
                actions = {
                    if (state.videos.size >= ENOUGH_TO_SEARCH) {
                        RoundIconButton(Icons.Filled.Search, stringResource(R.string.search_playlist), { model.query = "" })
                    }
                },
                modeBar = when {
                    selection.active -> {
                        { SelectionBar(chosen.size, rows.map(Video::id), selection) }
                    }
                    query != null -> {
                        { SearchBar(query, { model.query = it }, stringResource(R.string.search_playlist), { model.query = null }) }
                    }
                    else -> null
                },
                showHeader = query == null,
            ) {
                if (query == null && state.videos.size > 1) {
                    item("filters", contentType = "filters") {
                        PillRow(state.filters, state.filter, { stringResource(it.label) }, { model.filter = it }) {
                            FilterPill(
                                stringResource(playlist.sort.label), false, { sheet = Sheet.SORT },
                                icon = Icons.AutoMirrored.Filled.Sort, role = Role.Button,
                            )
                        }
                    }
                }
                items(rows, key = Video::key, contentType = { "video" }) { video ->
                    val selected = video.id in selection
                    SwipeToRemove(
                        { remove(listOf(video)) },
                        // The dragged row follows the finger, all others slide to their new places.
                        if (reorder.dragged == video.key) Modifier.reorderable(reorder) else Modifier.animateItem(),
                        enabled = !selection.active && reorder.dragged == null,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            when {
                                selection.active -> SelectionMark(selected, { selection.toggle(video.id) }, SelectionMarkSize)
                                arrangeable && !isTv -> DragHandle(reorder, video.key)
                            }
                            VideoRow(
                                video,
                                progress[video.id],
                                onClick = { if (selection.active) selection.toggle(video.id) else actions.play(video, rows) },
                                onMenu = if (selection.active) null else { { menuFor = video } },
                                Modifier.weight(1f).remembersFocus(video.key).semantics { if (selection.active) this.selected = selected },
                                highlighted = selected || video.id == playing,
                                pictureWidth = 120.dp,
                            )
                        }
                    }
                }
                if (rows.isEmpty()) {
                    item("empty") {
                        if (state.videos.isEmpty()) {
                            MessageBox(
                                stringResource(if (id == PlaylistEntity.WATCH_LATER_ID) R.string.watch_later_empty else R.string.playlist_empty),
                                stringResource(R.string.add_videos),
                            ) { actions.open(SearchRoute()) }
                        } else {
                            MessageBox(stringResource(R.string.no_results))
                        }
                    }
                }
            }
        }
        if (selection.active) {
            SelectionActions(chosen, onRemove = { remove(chosen) }, onDone = selection::end, playlistId = id)
        }
    }
}
