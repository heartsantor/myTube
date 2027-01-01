package io.github.heartsantor.mytube.player

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import io.github.heartsantor.mytube.data.ContentFilter
import io.github.heartsantor.mytube.data.LibraryRepository
import io.github.heartsantor.mytube.data.settings.SettingsStore
import io.github.heartsantor.mytube.model.Video
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Decides which video comes next and has it ready in time. Stops when somebody seems to have fallen asleep.
 *
 * @param start plays the current video of a queue
 */
@OptIn(UnstableApi::class)
internal class Autoplay(
    private val player: Player,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<PlaybackState>,
    private val settings: SettingsStore,
    private val network: Network,
    private val library: LibraryRepository,
    private val filter: () -> ContentFilter,
    private val nextVideo: NextVideo,
    private val start: (PlayQueue, paused: Boolean) -> Unit,
) {
    private val stillWatching = StillWatching(SystemClock::elapsedRealtime)
    private var countdown: Job? = null
    /** Suggestions that turned out not to play, such as videos made for kids. */
    private val unplayable = mutableSetOf<String>()
    private var replacedFor: String? = null
    private var replacements = 0

    /** False while nobody could see or stop a countdown. */
    var visible = false
        set(value) {
            field = value
            update()
        }

    fun nextInQueue(): PlayQueue? =
        state.value.playQueue.next(repeat = state.value.repeatMode == RepeatMode.ALL)

    /** What the "next" button leads to. */
    fun next(): PlayQueue? = nextInQueue() ?: nextSuggestion()

    /** The queue continued with a related video. */
    private fun nextSuggestion(): PlayQueue? {
        val queue = state.value.playQueue
        val video = suggestion(
            related = state.value.details?.related.orEmpty(),
            played = queue.videos.mapTo(unplayable.toMutableSet(), Video::id),
            watched = library.progress.value.keys,
            allowed = filter()::allows,
        ) ?: return null
        return queue.append(listOf(video)).run { copy(index = videos.lastIndex) }
    }

    private fun afterThis(paused: Boolean = !player.playWhenReady): AfterEnd = afterEnd(
        paused = paused,
        sleepAtEnd = state.value.sleepAtEnd,
        inQueue = nextInQueue() != null,
        suggestion = nextSuggestion() != null,
        autoplay = settings.current.autoplayNext,
        visible = visible,
    )

    /** To be called when the current video is nearly over. */
    fun prepareNext() {
        val after = afterThis(paused = false)
        val next = next()
        val repeats = player.repeatMode == Player.REPEAT_MODE_ONE || state.value.loop != null
        if (next == null || after == AfterEnd.STOP || repeats) nextVideo.clear()
        else nextVideo.prepare(next, join = after == AfterEnd.PLAY_NEXT, ::replaceSuggestion)
    }

    /** Somebody who did not choose the next video should not end up at one that does not play. */
    private fun replaceSuggestion(video: Video) {
        if (nextInQueue() != null || nextVideo.queue?.current?.id != video.id) return
        unplayable += video.id
        val playing = state.value.video?.id
        if (playing != replacedFor) replacements = 0
        replacedFor = playing
        // Every try costs several requests.
        if (replacements++ < MAX_REPLACEMENTS) prepareNext()
    }

    /** To be called after changes of the queue or the settings, because they decide what comes next. */
    fun update() {
        val s = state.value
        val repeatThis = s.repeatMode == RepeatMode.ONE || (s.repeatMode == RepeatMode.ALL && s.queue.size == 1)
        player.repeatMode = if (repeatThis && !s.sleepAtEnd) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        if (nextVideo.queue != null) prepareNext()
        if (s.upNext != null && (afterThis() != AfterEnd.COUNT_DOWN || next()?.current?.id != s.upNext.video.id)) {
            cancelCountdown()
            goOnOrStop()
        }
    }

    /** The video is over. Returns false if nothing else follows. */
    fun onEnded(): Boolean {
        state.update { it.copy(ended = true) }
        return goOnOrStop()
    }

    private fun goOnOrStop(): Boolean {
        val after = afterThis()
        val next = next()
        if (next == null || after == AfterEnd.STOP) return false
        if (after == AfterEnd.PLAY_NEXT || isQuestionDue()) {
            goOn(next)
        } else {
            val video = next.current ?: return false
            state.update { it.copy(upNext = UpNext(video, System.currentTimeMillis() + COUNTDOWN_MS)) }
            countdown = scope.launch {
                delay(COUNTDOWN_MS)
                // The queue may have changed around the next video.
                next()?.let(::goOn)
            }
        }
        return true
    }

    private fun goOn(queue: PlayQueue) {
        start(queue, isQuestionDue())
        askIfStillWatching()
    }

    fun cancelCountdown() {
        countdown?.cancel()
        if (state.value.upNext != null) state.update { it.copy(upNext = null) }
    }

    // "Are you still watching?"

    fun userIsActive() = stillWatching.userIsActive()

    fun isQuestionDue(): Boolean {
        val s = state.value
        // Whoever listens with a sleep timer wants to fall asleep, and the timer takes care of the rest.
        val asleepSoon = s.audioOnly && (s.sleepAtMs != null || s.sleepAtEnd)
        // Sound alone is so little data that there is no need to ask early.
        val costly = network.isMetered && visible && !s.audioOnly
        return settings.current.askStillWatching && !asleepSoon && stillWatching.isDue(costly)
    }

    /** To be called when one video has followed another without the user doing anything. */
    fun askIfStillWatching() {
        if (!isQuestionDue()) return
        player.pause()
        state.update { it.copy(stillWatching = true) }
    }

    private companion object {
        const val COUNTDOWN_MS = 5_000L
        const val MAX_REPLACEMENTS = 3
    }
}
