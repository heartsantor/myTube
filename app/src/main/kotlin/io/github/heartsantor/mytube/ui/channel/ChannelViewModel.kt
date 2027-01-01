package io.github.heartsantor.mytube.ui.channel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.MediaItemRef
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.isWatched
import io.github.heartsantor.mytube.ui.PagedList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * @param id see [io.github.heartsantor.mytube.data.remote.YouTubeRepository.channel]
 * @param startsAtHome false when the page opens with another tab, which then does not have to wait for the large first page
 */
class ChannelViewModel(private val container: AppContainer, private val id: String, private val startsAtHome: Boolean) : ViewModel() {
    data class State(
        val content: ChannelContent? = null,
        /** From the subscriptions, to show something before the page is here. */
        val known: Channel? = null,
        val isLoading: Boolean = true,
        val error: Throwable? = null,
    )

    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()

    /** The videos found in this channel; null while nothing was searched for. */
    private val _found = MutableStateFlow<Pair<String, PagedList<MediaItemRef>>?>(null)
    val found = _found.asStateFlow()

    private var loading: Job? = null
    private var queueing: Job? = null

    init {
        viewModelScope.launch {
            val subscription = container.library.subscription(id).first() ?: return@launch
            _state.update { it.copy(known = Channel(id, subscription.name, subscription.avatar)) }
        }
        load()
    }

    /** What is on the page stays until the new content is here. */
    fun load() {
        loading?.cancel()
        _state.update { it.copy(isLoading = true, error = null) }
        loading = viewModelScope.launch {
            try {
                val details = container.youTube.channel(id, startsAtHome)
                container.launch {
                    library.markVisited(details.channel.id)
                    library.addPicture(details.channel)
                }
                _state.update { it.copy(content = ChannelContent(details, viewModelScope, container.youTube), isLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    /** So that the message about it is not shown again when the user comes back to the page. */
    fun errorSeen() = _state.update { it.copy(error = null) }

    fun search(query: String) {
        val channel = state.value.content?.details?.channel ?: return
        val words = query.trim()
        if (words.isEmpty()) return
        _found.value = words to PagedList(viewModelScope, MediaItemRef::key) { container.youTube.channelSearch(channel, words) }
    }

    fun endSearch() {
        _found.value = null
    }

    /**
     * Starts with the videos that are here already, so nobody has to wait. More of [list] are loaded meanwhile and
     * put behind them.
     */
    fun playAll(list: PagedList<MediaItemRef>, onlyUnwatched: Boolean, shuffled: Boolean, start: (Video, List<Video>) -> Unit) {
        val first = playable(list, onlyUnwatched).let { if (shuffled) it.shuffled() else it }
        start(first.firstOrNull() ?: return, first)
        queueing?.cancel()
        queueing = viewModelScope.launch {
            list.loadUpTo(MAX_QUEUE)
            val playback = container.playback
            val queued = playback.state.value.queue.mapTo(HashSet()) { it.id }
            // Something else may have been started in the meantime.
            if (first.any { it.id !in queued }) return@launch
            val rest = playable(list, onlyUnwatched).filter { it.id !in queued }
            // Shuffling the whole queue again would bring back what was skipped.
            playback.continueQueue(if (shuffled) rest.shuffled() else rest)
        }
    }

    private fun playable(list: PagedList<MediaItemRef>, onlyUnwatched: Boolean): List<Video> {
        val progress = container.library.progress.value
        return list.state.value.items.filterIsInstance<Video>()
            .filter { !it.isUpcoming && container.filter.value.allows(it) && !(onlyUnwatched && progress[it.id].isWatched) }
    }

    private companion object {
        /** More than a day of watching for most channels. */
        const val MAX_QUEUE = 150
    }
}
