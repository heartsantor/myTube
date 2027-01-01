package io.github.heartsantor.mytube.ui.shorts

import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.data.ShortsToday
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.player.PlaybackError
import io.github.heartsantor.mytube.player.Reminder
import io.github.heartsantor.mytube.player.Reminders
import io.github.heartsantor.mytube.player.ShortPage
import io.github.heartsantor.mytube.player.isOnlyThisVideo
import io.github.heartsantor.mytube.player.tickNow
import io.github.heartsantor.mytube.player.toPlaybackError
import io.github.heartsantor.mytube.ui.player.VideoPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Whether more Shorts are on their way. */
@Immutable
data class ShortsLoading(val running: Boolean = true, val error: PlaybackError? = null)

/** @param opened the Short that was tapped somewhere else; null on the tab, which finds its own */
class ShortsViewModel(private val container: AppContainer, private val opened: OpenedShort?) : ViewModel() {
    val players = container.shortsPlayers()

    private val feed = ShortsFeed(
        related = container.youTube::shortsFeed,
        popular = container.youTube::firstShorts,
        watched = { container.library.progress.value.keys },
        allows = { allows(it) },
    )
    private val broken = MutableStateFlow(emptySet<String>())

    /** Opened on purpose, so it is shown even if its channel is hidden. */
    private val wanted = MutableStateFlow(opened?.video?.id)

    val videos: StateFlow<List<Video>> = combine(feed.list, container.filter, broken, wanted) { list, _, broken, _ ->
        list.videos.filter { it.id !in broken && allows(it) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _loading = MutableStateFlow(ShortsLoading())
    val loading: StateFlow<ShortsLoading> = _loading.asStateFlow()

    private val _currentId = MutableStateFlow(opened?.video?.id)
    /** The Short on the screen. */
    val currentId: StateFlow<String?> = _currentId.asStateFlow()

    private val _skipped = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** A Short that cannot be played has made room for the next one. */
    val skipped = _skipped.asSharedFlow()

    /** Null until it is known how much time is left today. */
    val today: StateFlow<ShortsToday?> = container.shortsLimit.today
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MS), null)

    private val timeForBreak = ShortsBreak()
    private val round = combine(currentId, players.pages) { id, pages -> pages[id]?.let { id to it.rounds } }.distinctUntilChanged()
    /** Null until that is known. */
    val onBreak: StateFlow<Boolean?> = combine(today, round) { today, round -> today?.let { timeForBreak.isDue(it.isOver, round) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MS), null)

    private val _reminder = MutableStateFlow<Reminder?>(null)
    /** Paused until the user calls [answer]. */
    val reminder: StateFlow<Reminder?> = _reminder.asStateFlow()

    /** More than what was opened is only offered to people who have not switched Shorts off. */
    val endless: StateFlow<Boolean> = container.settings.settings.map { isEndless(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, isEndless(container.settings.current))

    /** Where the pager is, in case the Short there is hidden on another page meanwhile. */
    private var place = 0
    private var active = false
    private var afterLast = false
    private val failures = ShortsFailures()
    private var loadJob: Job? = null
    private var clock: Job? = null
    private var page: VideoPage? = null

    init {
        start()
        viewModelScope.launch { players.pages.collect { pages -> pages.values.forEach(::onPage) } }
        viewModelScope.launch {
            container.settings.settings.map { it.shortsPlayNext }.distinctUntilChanged().collect { players.setLooping(!it) }
        }
        viewModelScope.launch {
            // Somebody has pressed play in the small player.
            container.playback.state.map { it.loading }.distinctUntilChanged().collect { if (it) players.makeRoom() }
        }
        viewModelScope.launch { container.playback.slept.collect { players.pause() } }
    }

    private fun isEndless(settings: Settings) = opened == null || !settings.hideShorts

    /** On this page the switch "Hide Shorts" does not count. */
    private fun allows(video: Video) = video.id == wanted.value || container.filter.value.allows(video.copy(isShort = false))

    private fun start() {
        if (opened == null) return load(::startMixed)
        val (video, list, fromChannel) = opened
        val channel = Channel(video.channelId, video.channelName, video.channelAvatar).takeIf { fromChannel && it.id.isNotEmpty() }
        feed.startWith(shortsAround(video, list), channel?.let { suspend { container.youTube.channelShorts(it) } })
        _loading.value = ShortsLoading(running = false)
    }

    /** New Shorts of subscribed channels, mixed with what fits to something watched or liked lately. */
    private suspend fun startMixed() {
        val watched = container.library.history(RECENTLY_WATCHED).first().map { it.video }.filter { it.isShort }
        val seen = container.library.watchedChannels().keys
        val own = container.library.feed(null).first().filter { it.isShort && it.id !in seen && allows(it) }.take(MAX_OWN)
        val liked = container.reactions.liked.first().filter { it.isShort }
        feed.startMixed(chooseSeed(watched, liked, own), own)
    }

    private fun load(prepare: suspend () -> Unit = {}) {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            _loading.value = ShortsLoading()
            try {
                prepare()
                if (endless.value) feed.more()
                _loading.value = ShortsLoading(running = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not load Shorts", e)
                _loading.value = ShortsLoading(running = false, e.toPlaybackError())
            }
        }
    }

    /** "Try again" while nothing or nothing more is there. */
    fun loadMore() {
        if (videos.value.isEmpty()) place = 0
        if (opened == null && feed.list.value.videos.isEmpty()) start() else load()
    }

    /** Another selection, after the tab was tapped again. */
    fun startAgain() {
        loadJob?.cancel()
        feed.startWith(emptyList())
        _currentId.value = null
        place = 0
        start()
    }

    /** Where the pager begins when somebody comes (back) to the page. */
    fun startIndex(videos: List<Video>): Int =
        videos.indexOfFirst { it.id == currentId.value }.takeIf { it >= 0 } ?: minOf(place, videos.lastIndex)

    /** To be called when a page has come to rest, and when the list has changed. Behind the last one nothing plays. */
    fun show(videos: List<Video>, index: Int) {
        val video = videos.getOrNull(index)
        _currentId.value = video?.id
        place = index
        if (active) {
            if (video == null) players.pause()
            else {
                players.show(videos, index)
                if (afterLast) players.play()
            }
        }
        afterLast = video == null
        if (endless.value && index >= videos.size - LOAD_AHEAD && loading.value.error != PlaybackError.BOT_CHECK) load()
    }

    /** Somebody looks at the page. */
    fun resume() {
        active = true
        val videos = videos.value
        val index = videos.indexOfFirst { it.id == currentId.value }
        if (index >= 0) players.show(videos, index)
        clock?.cancel()
        clock = viewModelScope.launch {
            while (true) {
                delay(SAVE_EVERY_MS)
                players.save()
                if (players.pages.value[currentId.value]?.player?.isPlaying == true) onWatched()
            }
        }
    }

    private fun onWatched() {
        container.shortsLimit.count(SAVE_EVERY_MS)
        val reminder = container.watchReminders.tickNow(container.settings.current)
        // A Short starts again and again, and would do so all night.
        if (reminder != null || container.playback.seemsForgotten) players.pause()
        _reminder.value = reminder
    }

    /** @param snooze see [Reminders.dismiss]; null closes the reminder without playing on, so it comes again */
    fun answer(snooze: Boolean?) {
        val reminder = _reminder.value ?: return
        _reminder.value = null
        if (snooze == null) return
        container.watchReminders.dismiss(reminder, snooze, System.currentTimeMillis())
        players.play()
    }

    fun rest() {
        active = false
        clock?.cancel()
        players.park()
    }

    private fun onPage(page: ShortPage) {
        val id = page.video.id
        if (page.details != null) feed.learn(page.video)
        if (page.hasPicture) failures.plays(id)
        // Pressing play on a headset is an answer too.
        if (page.playing) answer(snooze = true)
        if (page.error?.isOnlyThisVideo != true || id in broken.value) return
        // Behind the last one there is nothing to go on to yet.
        if (id == currentId.value && videos.value.lastOrNull()?.id == id) return
        if (!failures.maySkip()) return
        if (id == currentId.value) _skipped.tryEmit(Unit)
        broken.update { it + id }
    }

    /** The user has asked not to see this one, so it no longer counts that it was opened on purpose. */
    fun dropWanted() {
        wanted.value = null
    }

    fun allowMoreTime() {
        today.value?.let { container.shortsLimit.allowMore(it, MORE_MINUTES) }
    }

    /** With the comments, which are kept until those of another Short are opened. */
    fun page(videoId: String): VideoPage = page?.takeIf { it.videoId == videoId }
        ?: VideoPage(videoId, container.youTube, viewModelScope).also {
            page?.close()
            page = it
        }

    override fun onCleared() = players.release()

    companion object {
        const val MORE_MINUTES = 15

        private const val TAG = "Shorts"
        private const val MAX_OWN = 10
        private const val RECENTLY_WATCHED = 200

        /** The next page of the list is loaded when so many are left. */
        private const val LOAD_AHEAD = 5
        private const val SAVE_EVERY_MS = 10_000L
        private const val STOP_AFTER_MS = 2_000L
    }
}
