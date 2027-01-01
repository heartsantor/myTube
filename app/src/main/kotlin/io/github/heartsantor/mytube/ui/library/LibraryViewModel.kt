package io.github.heartsantor.mytube.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.data.WatchedVideo
import io.github.heartsantor.mytube.data.local.PlaylistEntity
import io.github.heartsantor.mytube.model.isWatched
import io.github.heartsantor.mytube.ui.formatSpan
import io.github.heartsantor.mytube.ui.playlist.PlaylistEntry
import io.github.heartsantor.mytube.ui.playlist.playlistEntries
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

class LibraryViewModel(container: AppContainer) : ViewModel() {
    /** @param today how long was watched, in words. It changes once a minute, the time behind it every few seconds. */
    data class Counts(val watchLater: Int, val unwatched: Int, val liked: Int, val moments: Int, val today: String)

    data class State(val history: List<WatchedVideo>, val playlists: List<PlaylistEntry>, val counts: Counts) {
        /** Nothing has been collected yet, so the page can only say what it is for. */
        val isNew get() = history.isEmpty() && playlists.isEmpty() && counts.watchLater + counts.liked + counts.moments == 0
    }

    private val counts = combine(
        container.library.playlistVideos(PlaylistEntity.WATCH_LATER_ID),
        container.library.progress,
        container.reactions.liked,
        container.moments.all,
        // Asked for anew whenever the page comes back, because the day may have changed.
        flow { emitAll(container.watchTime.days(1)) },
    ) { later, progress, liked, moments, days ->
        Counts(later.size, later.count { !progress[it.id].isWatched }, liked.size, moments.size, formatSpan(days.sumOf { it.watchedMs }))
    }.distinctUntilChanged()

    /** Null while loading. */
    val state: StateFlow<State?> = combine(
        container.library.history(limit = 20), container.library.playlistEntries(), counts, ::State,
    ).flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}
