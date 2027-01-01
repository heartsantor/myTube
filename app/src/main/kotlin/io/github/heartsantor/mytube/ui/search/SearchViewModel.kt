package io.github.heartsantor.mytube.ui.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.serialization.saved
import androidx.lifecycle.viewModelScope
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.data.remote.SearchResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.withContext

class SearchViewModel(
    private val container: AppContainer,
    savedState: SavedStateHandle,
    initialQuery: String?,
) : ViewModel() {
    /** Searched for again when the system has ended the app in the meantime. */
    private var request: SearchRequest? by savedState.saved { null }

    private val typed = MutableStateFlow("")

    /** Everything that was looked at for the present words, so that going back to a pill shows its results at once. */
    private val loaded = HashMap<SearchRequest, SearchResults>()

    private val _results = MutableStateFlow<Pair<SearchRequest, SearchResults>?>(null)

    /** What was asked for with what was found, null before the first search. */
    val results = _results.asStateFlow()

    private val words = typed.map(String::trim).distinctUntilChanged()

    private val stored = words.flatMapLatest { container.library.recentSearches(it, if (it.isEmpty()) 20 else 4) }

    /** The old suggestions stay until there are new ones, so the list does not flicker. */
    private val online = words.transformLatest { text ->
        if (text.isEmpty()) return@transformLatest emit(emptyList())
        delay(TYPING_PAUSE_MS)
        try {
            emit(container.youTube.suggestions(text))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Searching works without them, so nobody needs to hear about it.
            emit(emptyList())
        }
    }.onStart { emit(emptyList()) }

    val suggestions = combine(stored, online, ::suggestions)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        val last = request
        if (last != null) show(last) else initialQuery?.let(::search)
    }

    fun type(text: String) {
        typed.value = text
    }

    /** Filters belong to one search, so new words start without them. */
    fun search(query: String) {
        val words = query.trim()
        if (words.isEmpty()) return
        container.launch { library.rememberSearch(words) }
        loaded.clear()
        show(SearchRequest(words))
    }

    fun select(kind: SearchKind) = change { it.copy(kind = kind) }

    /** They cannot be used on what has been watched. */
    fun setFilters(filters: SearchFilters) =
        change { it.copy(filters = filters, kind = if (it.kind == SearchKind.WATCHED) SearchKind.VIDEOS else it.kind) }

    /** Searches for what was typed although YouTube would correct it. */
    fun searchExactly() = change { it.copy(exact = true) }

    fun forget(query: String) = container.launch { library.forgetSearch(query) }

    fun forgetAll() = container.launch { library.clearSearches() }

    private fun change(change: (SearchRequest) -> SearchRequest) {
        request?.let { show(change(it)) }
    }

    private fun show(request: SearchRequest) {
        this.request = request
        val asked = request.copy(kind = request.kind.asked)
        _results.value = request to loaded.getOrPut(asked) {
            SearchResults(asked, viewModelScope) {
                if (it.kind == SearchKind.WATCHED) watched(it.query) else container.youTube.search(it.query, it.options)
            }
        }
    }

    private suspend fun watched(query: String) = withContext(Dispatchers.Default) {
        val videos = container.library.history().first().map { it.video }.withWords(query)
        SearchResult(videos, shorts = emptyList(), suggestion = null, corrected = null, next = null)
    }

    private companion object {
        const val TYPING_PAUSE_MS = 150L
    }
}
