package io.github.heartsantor.mytube.ui.playlist

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.data.remote.MixPage
import io.github.heartsantor.mytube.model.RemotePlaylist
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.player.OpenList
import io.github.heartsantor.mytube.ui.PagedList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class PlaylistViewModel(private val container: AppContainer, private val id: String) : ViewModel() {
    /** A mix is made up by YouTube while it is listened to, so it has neither a number of videos nor an end. */
    val isMix = MixPage.isMix(id)

    private val _playlist = MutableStateFlow<RemotePlaylist?>(null)
    val playlist = _playlist.asStateFlow()

    val videos = PagedList(viewModelScope, Video::key) {
        container.youTube.playlist(id).also { _playlist.value = it.playlist }.videos
    }

    /** How many videos are here while the user waits for the whole list. @property total -1 when unknown */
    data class Loaded(val count: Int, val total: Long)

    private val _loaded = MutableStateFlow<Loaded?>(null)

    /** Null while nobody waits. */
    val loaded = _loaded.asStateFlow()

    private val lock = Mutex()

    /** As much of the list as was loaded, with at most [loadedUpTo] videos. */
    private var all: List<Video>? = null
    private var loadedUpTo = 0

    /** Starts with what is on the screen; the rest of the list follows by itself. */
    fun play(video: Video, queue: List<Video>, start: (Video, List<Video>) -> Unit) {
        start(video, queue)
        if (isMix) return goOnFrom(queue, video)
        if (!videos.state.value.hasMore) return
        container.launch {
            val all = everything() ?: return@launch
            val queued = playback.state.value.queue.mapTo(HashSet()) { it.id }
            // Something else may have been started in the meantime.
            if (queue.all { it.id in queued }) {
                playback.continueQueue(all.filter { it.id !in queued && filter.value.allows(it) })
            }
        }
    }

    /** A mix is never complete, so the queue asks for more when it gets to its end. */
    private fun goOnFrom(queue: List<Video>, playing: Video) {
        val last = videos.state.value.items.lastOrNull() ?: return
        container.playback.playWithin(queue, playing, OpenList(id, last.id))
    }

    /** Waits for the whole list, because otherwise only its beginning would be shuffled. */
    fun shuffle(shown: List<Video>, start: (Video, List<Video>) -> Unit) {
        if (loaded.value != null) return
        viewModelScope.launch {
            val videos = waitForAll()?.filter(container.filter.value::allows)
            val shuffled = videos.orEmpty().ifEmpty { shown }.shuffled()
            start(shuffled.first(), shuffled)
            if (isMix) goOnFrom(shuffled, shuffled.first())
        }
    }

    fun copy(onDone: (id: Long, count: Int) -> Unit, onFailed: () -> Unit) {
        if (loaded.value != null) return
        // The list has to become complete even when the user leaves the page.
        container.launch {
            val title = playlist.value?.title
            val videos = waitForAll(max = Int.MAX_VALUE)
            if (title == null || videos.isNullOrEmpty()) return@launch onFailed()
            val copy = library.createPlaylist(title)
            library.addToPlaylist(copy, videos)
            onDone(copy, videos.size)
        }
    }

    private suspend fun waitForAll(max: Int = MAX_IN_QUEUE): List<Video>? {
        _loaded.value = Loaded(videos.state.value.items.size, (playlist.value?.videoCount ?: -1).coerceAtMost(max.toLong()))
        try {
            return everything(max)
        } finally {
            _loaded.value = null
        }
    }

    /** Null when it could not be loaded. Of a mix, only what has been looked at so far. */
    private suspend fun everything(max: Int = MAX_IN_QUEUE): List<Video>? = lock.withLock {
        val state = videos.state.value
        if (isMix || !state.hasMore && state.items.isNotEmpty()) return state.items
        all?.takeIf { it.size < loadedUpTo || max <= loadedUpTo }?.let { return it.take(max) }
        try {
            container.youTube.playlist(id).videos.allVideos(max) { count ->
                _loaded.update { it?.copy(count = maxOf(it.count, count)) }
            }.also {
                all = it
                loadedUpTo = max
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Playlist", "Could not load all of $id", e)
            null
        }
    }

    private companion object {
        /** Nobody gets to the end of such a queue. */
        const val MAX_IN_QUEUE = 1_000
    }
}
