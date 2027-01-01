package io.github.heartsantor.mytube.ui.playlist

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.data.local.PlaylistSort
import io.github.heartsantor.mytube.data.local.PlaylistSummary
import io.github.heartsantor.mytube.model.Video
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class LocalPlaylistViewModel(private val container: AppContainer, private val id: Long) : ViewModel() {
    private val library = container.library

    /**
     * @param playlist null when it has been deleted
     * @param videos all of them in the chosen order
     * @param shown what is left after searching for [query] or filtering
     */
    data class State(
        val playlist: PlaylistSummary?,
        val videos: List<Video>,
        val shown: List<Video>,
        val filters: List<VideoFilter>,
        val filter: VideoFilter,
        val query: String?,
    )

    var filter by mutableStateOf(VideoFilter.ALL)

    /** Null while the list is not being searched. */
    var query by mutableStateOf<String?>(null)

    val selection = Selection()

    /** The order the user is making by dragging, until the database has it as well. */
    var arranged by mutableStateOf<List<Video>?>(null)
        private set
    private var waiting: Job? = null

    private val content = combine(library.playlists, library.playlistVideos(id), library.playlistItems(id)) { playlists, videos, items ->
        val playlist = playlists.find { it.id == id }
        playlist to videos.sortedFor(playlist?.sort ?: PlaylistSort.MANUAL, items.associate { it.videoId to it.addedAt })
    }

    /** Null while loading. */
    val state: StateFlow<State?> = combine(
        content,
        snapshotFlow { filter },
        snapshotFlow { query },
        library.progress,
    ) { (playlist, videos), filter, query, progress ->
        val filters = if (videos.size >= ENOUGH_TO_FILTER) usefulFilters(videos, FILTERS, progress) else emptyList()
        val active = filter.takeIf { it in filters } ?: VideoFilter.ALL
        State(
            playlist,
            videos,
            shown = videos.filter { if (query != null) it.matches(query.trim()) else active.allows(it, progress[it.id]) },
            filters,
            active,
            query,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun sortBy(sort: PlaylistSort) = container.launch { library.setPlaylistSort(id, sort) }

    /** Moves a row on the screen only; [saveOrder] makes it last. */
    fun move(fromKey: Any, toKey: Any) {
        waiting?.cancel()
        val rows = arranged ?: state.value?.videos ?: return
        val from = rows.indexOfFirst { it.key == fromKey }
        val to = rows.indexOfFirst { it.key == toKey }
        // A row can have been removed while it was in the hand.
        if (from >= 0 && to >= 0) arranged = rows.moved(from, to)
    }

    fun saveOrder() {
        val ids = arranged?.map(Video::id) ?: return
        container.launch { library.reorderPlaylist(id, ids) }
        waiting?.cancel()
        waiting = viewModelScope.launch {
            // Giving up the new order any earlier would show the old one for a moment.
            withTimeoutOrNull(2_000) { state.first { it?.videos?.map(Video::id) == ids } }
            arranged = null
        }
    }

    /** @param onDone gets a way to undo it */
    fun moveTo(video: Video, index: Int, onDone: (undo: () -> Unit) -> Unit) {
        val before = state.value?.videos?.map(Video::id) ?: return
        val from = before.indexOf(video.id)
        if (from < 0) return
        container.launch { library.reorderPlaylist(id, before.moved(from, index)) }
        onDone { container.launch { library.reorderPlaylist(id, before) } }
    }

    fun remove(videos: List<Video>, onDone: (undo: () -> Unit) -> Unit) = container.launch {
        val removed = library.removeFromPlaylist(id, *videos.map(Video::id).toTypedArray())
        onDone { container.launch { library.restoreToPlaylist(removed) } }
    }

    fun describe(name: String, description: String) = container.launch { library.describePlaylist(id, name, description) }

    /** @param onDone gets a way to undo it */
    fun setCover(videoId: String?, onDone: (undo: () -> Unit) -> Unit) {
        val before = state.value?.playlist?.cover
        container.launch { library.setPlaylistCover(id, videoId) }
        onDone { container.launch { library.setPlaylistCover(id, before) } }
    }

    fun delete() = container.launch { library.deletePlaylist(id) }

    private companion object {
        val FILTERS = listOf(VideoFilter.ALL, VideoFilter.VIDEOS, VideoFilter.SHORTS, VideoFilter.UNWATCHED)

        /** Fewer videos than this are seen at a glance. */
        const val ENOUGH_TO_FILTER = 6
    }
}
