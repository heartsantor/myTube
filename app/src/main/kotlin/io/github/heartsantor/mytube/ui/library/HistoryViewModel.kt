package io.github.heartsantor.mytube.ui.library

import android.text.format.DateFormat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.data.WatchedVideo
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.ui.playlist.Selection
import io.github.heartsantor.mytube.ui.playlist.VideoFilter
import io.github.heartsantor.mytube.ui.playlist.matches
import io.github.heartsantor.mytube.ui.playlist.usefulFilters
import io.github.heartsantor.mytube.ui.withOwnDigits
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn

class HistoryViewModel(private val container: AppContainer) : ViewModel() {
    private val library = container.library

    /**
     * @param videos the history as far as it has been read, each video once
     * @param isWhole there is nothing older
     * @param days what is left of it after searching for [query] and filtering
     * @param dates the day of each heading in words
     */
    data class State(
        val videos: List<Video>,
        val isWhole: Boolean,
        val days: List<HistoryDay>,
        val dates: Map<LocalDate, String>,
        val filters: List<VideoFilter>,
        val filter: VideoFilter,
        val query: String,
    ) {
        /** The ids of all videos in [days]. */
        val shown = days.flatMapTo(LinkedHashSet()) { day -> (day.videos + day.shorts).map { it.video.id } }
    }

    var query by mutableStateOf("")
    var filter by mutableStateOf(VideoFilter.ALL)
    val selection = Selection()

    /** How many entries are read. A history of years would take a while, and hardly anybody scrolls that far. */
    private var limit by mutableIntStateOf(PART)

    private class Read(val entries: List<WatchedVideo>, val isWhole: Boolean)

    /** Searching, filtering and choosing are about everything. After that it stays, or the list would end above the reader. */
    private val read = snapshotFlow { if (query.isNotBlank() || filter != VideoFilter.ALL || selection.active) ALL else limit }
        .onEach { limit = it }
        .flatMapLatest { limit -> library.historyByDay(limit).map { Read(it, limit == ALL || it.size < limit) } }

    /** Somebody has scrolled to the end of what is there. */
    fun readMore() {
        if (limit != ALL && state.value?.isWhole == false) limit += PART
    }

    fun readAll() {
        limit = ALL
    }

    /** Null while loading. */
    val state: StateFlow<State?> = combine(read, snapshotFlow { query }, snapshotFlow { filter }) { read, query, filter ->
        val watched = read.entries
        val found = watched.filter { it.video.matches(query.trim()) }
        val filters = usefulFilters(found.map { it.video }, FILTERS)
        val active = filter.takeIf { it in filters } ?: VideoFilter.ALL
        val days = groupByDay(found.filter { active.allows(it.video, it.progress) })
        State(watched.map { it.video }.distinctBy { it.id }, read.isWhole, days, inWords(days.map { it.date }), filters, active, query)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** "Monday, 4 May" in the user's language; the year only where it is not this one. */
    private fun inWords(dates: List<LocalDate>): Map<LocalDate, String> {
        val locale = Locale.getDefault()
        fun format(parts: String) = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, parts), locale).withOwnDigits()
        val thisYear = LocalDate.now().year
        val short = format("EEEEdMMMM")
        val long = format("EEEEdMMMMyyyy")
        return dates.associateWith { it.format(if (it.year == thisYear) short else long) }
    }

    /** @param onDone gets a way to undo it */
    fun remove(videoIds: List<String>, onDone: (undo: () -> Unit) -> Unit) = container.launch {
        val removed = library.removeFromHistory(*videoIds.toTypedArray())
        onDone { container.launch { library.restoreHistory(removed) } }
    }

    fun setPaused(paused: Boolean) = container.launch { settings.update { it.copy(saveHistory = !paused) } }

    private companion object {
        const val PART = 500
        const val ALL = -1
        val FILTERS = listOf(VideoFilter.ALL, VideoFilter.VIDEOS, VideoFilter.SHORTS, VideoFilter.LIVE)
    }
}
