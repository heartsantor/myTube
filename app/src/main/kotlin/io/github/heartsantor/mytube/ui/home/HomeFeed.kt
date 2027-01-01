package io.github.heartsantor.mytube.ui.home

import io.github.heartsantor.mytube.data.feed.FeedBuilder
import io.github.heartsantor.mytube.data.feed.FeedFile
import io.github.heartsantor.mytube.data.feed.StoredFeed
import io.github.heartsantor.mytube.data.remote.Topic
import io.github.heartsantor.mytube.model.Video
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeFeedState(
    /** False until it is known whether there is a list from the last time. */
    val ready: Boolean = false,
    /** When the list was made, which also tells one list from another. 0 as long as there is none. */
    val builtAt: Long = 0,
    val videos: List<Video> = emptyList(),
    /** Null until somebody gets to them. */
    val shorts: List<Video>? = null,
    /** What the person likes, the most important one first. */
    val liked: List<Topic> = emptyList(),
    val loading: Boolean = false,
    /** The person has asked for a new list and waits for it. */
    val refreshing: Boolean = false,
    /** A newer list is there, but it does not replace this one before the person wants it. */
    val hasNewer: Boolean = false,
    /** Why there is no new list, and why this one does not go on. */
    val refreshError: Exception? = null,
    val moreError: Exception? = null,
    val atEnd: Boolean = false,
)

/**
 * The endless list on Home. It starts with the one from the last time and stays as it is while somebody
 * looks at it: new videos wait until they are asked for, or come at the end.
 *
 * All functions belong on the main thread.
 *
 * @param last the list from the last time, which [keep] has stored
 * @param build makes a feed; the lists are those of [FeedBuilder]
 */
class HomeFeed(
    private val scope: CoroutineScope,
    private val last: suspend () -> StoredFeed?,
    private val keep: suspend (StoredFeed) -> Unit,
    private val country: () -> String,
    private val build: suspend (shownBefore: List<Video>, continued: List<Video>) -> FeedBuilder,
    private val findShorts: suspend () -> List<Video>,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private class Made(val builder: FeedBuilder, val videos: List<Video>, val at: Long)

    private val _state = MutableStateFlow(HomeFeedState())
    val state = _state.asStateFlow()

    /** Continues the list on the screen. Null for a stored one that nobody has reached the end of yet. */
    private var builder: FeedBuilder? = null
    private var newer: Made? = null

    /** How new the videos are. Once a newer list has come at the end, that is later than when this one was made. */
    private var madeAt = 0L
    private var shownCountry = country()
    private var triedAt = 0L
    private var showAtOnce = false
    private var refreshJob: Job? = null
    private var moreJob: Job? = null
    private var shortsJob: Job? = null

    init {
        scope.launch {
            val stored = last()?.takeIf { it.country == shownCountry && it.videos.isNotEmpty() }
            madeAt = stored?.builtAt ?: 0
            _state.update {
                if (stored == null) it.copy(ready = true)
                else it.copy(ready = true, builtAt = stored.builtAt, videos = stored.videos, shorts = stored.shorts, liked = stored.liked)
            }
            refreshIfOld()
        }
    }

    /** For when Home comes into view. */
    fun refreshIfOld() {
        if (!_state.value.ready || refreshJob?.isActive == true) return
        val time = now()
        // Another country has other videos, so there is no reason to keep these.
        if (country() != shownCountry) return rebuild()
        val isOld = time - (newer?.at ?: madeAt) !in 0..KEEP_MS
        // Without a connection, asking again at every visit would be of no use.
        if (isOld && time - triedAt !in 0..PAUSE_MS) start()
    }

    /** The person pulls the list down. */
    fun refresh() {
        if (!_state.value.ready) return
        if (newer != null) return showNewer()
        showAtOnce = true
        _state.update { it.copy(refreshing = it.videos.isNotEmpty()) }
        if (refreshJob?.isActive != true) start()
    }

    /** Starts from the beginning, because what the person likes has changed. */
    fun rebuild() {
        refreshJob?.cancel()
        moreJob?.cancel()
        newer = null
        _state.update { it.copy(hasNewer = false) }
        refresh()
    }

    /** Drops the list also when there is no new one yet, because it was made from what the person has watched. */
    fun forget() {
        builder = null
        madeAt = 0
        _state.value = HomeFeedState(ready = true)
        store(StoredFeed(0, shownCountry, emptyList(), emptyList()))
        rebuild()
    }

    private fun start() {
        triedAt = now()
        _state.update { it.copy(loading = it.loading || it.videos.isEmpty(), refreshError = null, moreError = null) }
        refreshJob = scope.launch {
            try {
                val made = make(shownBefore = _state.value.videos)
                if (showAtOnce || _state.value.videos.isEmpty()) {
                    show(made)
                } else {
                    newer = made
                    _state.update { it.copy(hasNewer = true) }
                }
                store(StoredFeed(made.at, shownCountry, made.builder.liked, made.videos))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, refreshing = false, refreshError = e) }
            }
            showAtOnce = false
        }
    }

    private suspend fun make(shownBefore: List<Video>): Made {
        val madeFor = country()
        val builder = build(shownBefore, emptyList())
        // With nothing on the screen, what is on the device has to do. The rest comes when somebody scrolls.
        var videos = if (shownBefore.isEmpty()) builder.fromDevice() else emptyList()
        if (videos.isEmpty()) {
            builder.load()
            videos = builder.more()
        }
        shownCountry = madeFor
        return Made(builder, videos, now())
    }

    private fun show(made: Made) {
        moreJob?.cancel()
        builder = made.builder
        newer = null
        madeAt = made.at
        _state.value = HomeFeedState(
            ready = true, builtAt = made.at, videos = made.videos, liked = made.builder.liked, atEnd = made.videos.isEmpty(),
        )
    }

    fun showNewer() {
        show(newer ?: return)
    }

    fun loadMore() {
        val state = _state.value
        if (state.videos.isEmpty() || state.refreshing || state.atEnd || moreJob?.isActive == true) return
        _state.update { it.copy(loading = true, moreError = null) }
        moreJob = scope.launch {
            try {
                val before = _state.value.videos
                val more = next(before.mapTo(HashSet(), Video::id))
                _state.update { it.copy(videos = before + more, loading = false, atEnd = more.isEmpty()) }
                if (before.size < FeedFile.MAX_VIDEOS) storeShown()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, moreError = e) }
            }
        }
    }

    private suspend fun next(shown: Set<String>): List<Video> {
        // At the end of the list, the newer one is simply what comes next, also when it is still on its way.
        // It may hold some of the same videos.
        refreshJob?.join()
        var videos = takeNewer() ?: continued().more()
        while (videos.isNotEmpty() && videos.all { it.id in shown }) videos = continued().more()
        return videos.filter { it.id !in shown }
    }

    private fun takeNewer(): List<Video>? = newer?.let { made ->
        newer = null
        builder = made.builder
        madeAt = made.at
        _state.update { it.copy(hasNewer = false) }
        made.videos
    }

    private suspend fun continued(): FeedBuilder =
        builder ?: build(emptyList(), _state.value.videos).also { builder = it }

    /** Only asked for when the place for them comes into view. */
    fun loadShorts() {
        if (_state.value.shorts != null || shortsJob?.isActive == true) return
        shortsJob = scope.launch {
            val shorts = findShorts()
            _state.update { it.copy(shorts = shorts) }
            storeShown()
        }
    }

    /** Keeps what has been added to the list, unless a newer one has taken its place in the file. */
    private fun storeShown() {
        val state = _state.value
        if (newer == null && madeAt == state.builtAt) {
            // Without any Shorts, the next start should look for them again.
            store(StoredFeed(state.builtAt, shownCountry, state.liked, state.videos, state.shorts?.ifEmpty { null }))
        }
    }

    /** Nothing waits for this. */
    private fun store(feed: StoredFeed) {
        scope.launch { keep(feed) }
    }

    private companion object {
        val KEEP_MS = TimeUnit.MINUTES.toMillis(30)
        val PAUSE_MS = TimeUnit.MINUTES.toMillis(1)
    }
}
