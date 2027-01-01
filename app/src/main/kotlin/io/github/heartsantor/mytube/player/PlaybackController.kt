package io.github.heartsantor.mytube.player

import android.content.Context
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import io.github.heartsantor.mytube.data.ChannelSettings
import io.github.heartsantor.mytube.data.ContentFilter
import io.github.heartsantor.mytube.data.LibraryRepository
import io.github.heartsantor.mytube.data.WatchTime
import io.github.heartsantor.mytube.data.remote.SkipSegment
import io.github.heartsantor.mytube.data.remote.SponsorBlock
import io.github.heartsantor.mytube.data.remote.TranscriptCue
import io.github.heartsantor.mytube.data.settings.BackgroundMode
import io.github.heartsantor.mytube.data.settings.SettingsStore
import io.github.heartsantor.mytube.model.Video
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Everything the app can do with the player. It outlives the screens, so playback goes on while the user
 * browses. The work itself is done by the parts of the [PlayerEngine].
 *
 * Must only be used on the main thread.
 */
@OptIn(UnstableApi::class)
class PlaybackController internal constructor(
    context: Context,
    loader: StreamLoader,
    sponsorBlock: SponsorBlock,
    library: LibraryRepository,
    watchTime: WatchTime,
    private val channelSettings: ChannelSettings,
    filter: () -> ContentFilter,
    network: Network,
    /** Shared with the Shorts, because a break is a break from both. */
    reminders: Reminders,
    private val settings: SettingsStore,
    private val mediaSources: MediaSources,
    /** Asks for captions in another language, see [translateCaptions]. */
    translate: suspend (videoId: String, language: String, from: String?) -> List<TranscriptCue>?,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val _slept = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** The sleep timer has run out, which also counts for what plays in another player. */
    val slept: SharedFlow<Unit> = _slept.asSharedFlow()

    private val sessions = SessionKeeper(SessionFile.of(context), state, settings, scope) {
        engine.loading.positionMs
    }
    private val lazyEngine: Lazy<PlayerEngine> = lazy {
        PlayerEngine(
            context = context,
            joined = loader.joined,
            preparer = VideoPreparer(loader, sponsorBlock, library, channelSettings, settings, scope),
            mediaSources = mediaSources,
            watchTime = watchTime,
            filter = filter,
            library = library,
            channelSettings = channelSettings,
            settings = settings,
            network = network,
            reminders = reminders,
            scope = scope,
            state = _state,
            sessions = sessions,
            translate = translate,
            onSleep = { _slept.tryEmit(Unit) },
        ).also {
            it.inBackground = inBackground
            it.tracks.windowLines = windowLines
        }
    }
    private val engine by lazyEngine

    /** Created on first use, which takes a moment. [playerOrNull] avoids that. */
    val player: ExoPlayer get() = engine.player

    fun playerOrNull(): ExoPlayer? = if (lazyEngine.isInitialized()) engine.player else null

    private val hasVideo get() = state.value.video != null
    private var inBackground = true
    private var windowLines: Int? = null
    private var queueBefore: PlayQueue? = null
    private var stopped: StoppedSession? = null
    private var replaced: ReplacedQueue? = null

    private class StoppedSession(
        val state: PlaybackState,
        val usualSpeed: Float,
        val positionMs: Long,
        val playing: Boolean,
        val at: Long,
    )

    private class ReplacedQueue(val queue: PlayQueue, val positionMs: Long, val playing: Boolean)

    /**
     * Does the slow part of starting the player while nobody is waiting for it, and brings back what was
     * playing when the app was last used.
     */
    suspend fun warmUp() {
        withContext(Dispatchers.Default) {
            VideoCodecs.order(settings.current.codec)
            mediaSources.openCache()
        }
        awaitIdle()
        restoreLastSession()
        player
    }

    private suspend fun awaitIdle() = suspendCancellableCoroutine { waiting ->
        Looper.myQueue().addIdleHandler {
            waiting.resume(Unit)
            false
        }
    }

    // Starting and moving between videos

    /**
     * @param startMs null continues where the user stopped last time
     * @return whether this has taken the place of videos the user had put into the queue. [undoPlay] brings them back.
     */
    fun play(video: Video, queue: List<Video> = listOf(video), startMs: Long? = null): Boolean {
        val index = queue.indexOfFirst { it.id == video.id }
        val wanted = if (index < 0) PlayQueue(listOf(video)) else PlayQueue(queue, index)
        val playing = state.value.video
        val before = state.value.playQueue
        val isLoss = before.byHand && state.value.hasNext
        if (startMs == null && playing?.id == video.id && canGoOn) {
            replaced = null
            player.play()
            // What plays already is not loaded again, and on its own it says nothing about what comes after it.
            if (wanted.videos.size == 1) return false
            changeQueue(wanted.replaceCurrent(playing), undo = isLoss)
            return isLoss
        }
        replaced = if (isLoss) ReplacedQueue(before, restartPosition, isPlaying) else null
        queueBefore = null
        stopped = null
        engine.start(wanted, startMs)
        return isLoss
    }

    /** Goes back to the queue that [play] has replaced, and to where its video was. */
    fun undoPlay() {
        val before = replaced ?: return undoQueueChange()
        replaced = null
        // At 0 it had not been loaded yet, and then the history knows more.
        engine.start(before.queue, before.positionMs.takeIf { it > 0 }, paused = !before.playing)
    }

    /** Starts [video] at once. What waits in the queue comes after it instead of being lost. */
    fun playBeforeQueue(video: Video) {
        val queue = state.value.playQueue.insertNext(video)
        engine.start(queue.next(repeat = false) ?: queue)
    }

    /** For a tap on an entry of the queue, which may contain the same video twice. */
    fun playFromQueue(index: Int) {
        if (index == state.value.queueIndex && canGoOn) player.play()
        else if (index in state.value.queue.indices) engine.start(state.value.playQueue.copy(index = index))
    }

    /** The video is neither over nor has it failed. */
    private val canGoOn get() = hasVideo && state.value.error == null && !state.value.ended

    /** Plays or is about to. An empty player and a video that is over do neither, whatever was pressed before. */
    val isPlaying: Boolean
        get() = playerOrNull()?.run { playWhenReady && playbackState != Player.STATE_IDLE && playbackState != Player.STATE_ENDED } == true

    fun togglePlay() = if (isPlaying) player.pause() else resume()

    /** Goes on, starts again what is over, and tries again what has failed. */
    fun resume() {
        if (state.value.error != null) return retry()
        if (state.value.ended) player.seekTo(0)
        player.play()
    }

    fun next() {
        if (hasVideo) engine.autoplay.next()?.let { engine.start(it) }
    }

    /** Like on every player: the first press goes back to the start of the video. That of a stream may be hours away. */
    fun previous() {
        val video = state.value.video ?: return
        val before = state.value.playQueue.previous()
        when {
            !video.isLive && (player.currentPosition > RESTART_THRESHOLD_MS || before == null) -> player.seekTo(0)
            before != null -> engine.start(before)
        }
    }

    fun retry() {
        if (hasVideo) engine.loading.retry()
    }

    /** Asks again for what belongs to the video besides its picture and sound, see [PlaybackState.pageFailed]. */
    fun retryPage() = engine.loading.retryPage()

    /** To be called when the player is opened: loads what only waits in the small player, without starting it. */
    fun loadWaiting() {
        if (hasVideo) engine.loading.loadParked()
    }

    /** Stays at a video that does not play instead of going on with the queue. */
    fun cancelSkip() = engine.loading.cancelSkip()

    /** Ends the countdown by starting the video at once. */
    fun playUpNext() {
        if (state.value.upNext != null) next()
    }

    fun cancelUpNext() = engine.autoplay.cancelCountdown()

    /** To be called for every touch and key, so that nobody is asked whether they are still watching. */
    fun userIsActive() {
        if (lazyEngine.isInitialized()) engine.autoplay.userIsActive()
    }

    /** Nobody has touched anything for so long that nothing should go on playing. */
    val seemsForgotten: Boolean get() = engine.autoplay.isQuestionDue()

    // Queue

    /** With nothing playing, the video waits in the small player. */
    fun playNext(video: Video) = add(listOf(video)) { insertNext(video) }

    fun addToQueue(video: Video) = addToQueue(listOf(video))

    fun addToQueue(videos: List<Video>) = add(videos) { append(videos) }

    /** Puts the [list] the [video] is from around it in the queue, if it still plays. More of its [source] follows by itself. */
    fun playWithin(list: List<Video>, video: Video, source: OpenList?) {
        if (state.value.video?.id == video.id) changeQueue(state.value.playQueue.within(list, source))
    }

    /** Adds the next part of a list, unless something else was started while it was loaded. */
    internal fun continueQueue(source: OpenList, more: List<Video>) {
        if (state.value.queueSource == source) changeQueue(state.value.playQueue.continued(more))
    }

    private fun add(videos: List<Video>, change: PlayQueue.() -> PlayQueue) {
        if (videos.isEmpty()) return
        if (hasVideo) return changeQueue(state.value.playQueue.change().copy(byHand = true))
        engine.loading.park(PlayQueue(videos, byHand = true), positionMs = 0)
        sessions.save()
    }

    /** The rest of a list that was started before all of it was known. */
    fun continueQueue(videos: List<Video>) = changeQueue(state.value.playQueue.append(videos))

    /** Removing the current video goes on with the one after it. */
    fun removeFromQueue(index: Int) {
        val queue = state.value.playQueue
        if (index !in queue.videos.indices) return
        val rest = queue.remove(index)
        when {
            rest.videos.isEmpty() -> stop()
            index == queue.index -> {
                engine.start(rest, paused = !player.playWhenReady)
                queueBefore = queue
            }
            else -> changeQueue(rest, undo = true)
        }
    }

    fun moveInQueue(from: Int, to: Int) = changeQueue(state.value.playQueue.move(from, to).copy(byHand = true), undo = true)

    /** The current video stays. */
    fun clearQueue() = changeQueue(state.value.playQueue.clear(), undo = true)

    fun shuffleQueue() = changeQueue(state.value.playQueue.shuffled(), undo = true)

    /** Takes back the last removal, move, shuffle or clearing. What plays goes on. */
    fun undoQueueChange() {
        // Removing the only video has closed the player.
        val before = queueBefore ?: return undoStop()
        queueBefore = null
        changeQueue(state.value.playQueue.restoredFrom(before))
    }

    private fun changeQueue(queue: PlayQueue, undo: Boolean = false) {
        if (!hasVideo) return
        queueBefore = state.value.playQueue.takeIf { undo }
        _state.update { it.with(queue) }
        engine.autoplay.update()
        sessions.save()
    }

    // Stopping and coming back

    /** Closes the player. [undoStop] brings it back for a few seconds. */
    fun stop() {
        if (!hasVideo) return
        val state = state.value
        stopped = StoppedSession(
            state = state.startingWith(state.playQueue).copy(sleepAtMs = null, sleepAtEnd = false),
            usualSpeed = engine.speed.usual,
            positionMs = restartPosition,
            playing = player.playWhenReady && !state.ended,
            at = SystemClock.elapsedRealtime(),
        )
        queueBefore = null
        replaced = null
        engine.stop()
        sessions.delete()
    }

    fun undoStop() {
        val last = stopped?.takeIf { !hasVideo && SystemClock.elapsedRealtime() - it.at < UNDO_STOP_MS } ?: return
        stopped = null
        _state.value = last.state
        engine.speed.usual = last.usualSpeed
        engine.setMuted(last.state.muted)
        // At 0 it had not been loaded yet, and then the history knows more.
        engine.start(last.state.playQueue, last.positionMs.takeIf { it > 0 }, paused = !last.playing)
    }

    /** Where the video goes on after it has been unloaded. One that is over starts again. */
    private val restartPosition get() = if (state.value.ended) 0 else engine.loading.positionMs

    /** The app has been swiped away. What was playing is offered again next time. */
    internal fun closeForLater() {
        if (!hasVideo) return
        sessions.save()
        engine.stop()
    }

    /** Keeps the video in the small player, but frees everything that was loaded, also the video decoder. */
    internal fun unload() {
        if (hasVideo && !engine.loading.isParked) engine.loading.park(state.value.playQueue, restartPosition)
    }

    /** The notification was swiped away. That must not empty the page of somebody who is looking at it. */
    internal fun onNotificationDismissed() = if (inBackground) unload() else player.pause()

    /** Puts what was playing last into the small player, unless there is something in it already. */
    internal suspend fun restoreLastSession() {
        // One that was opened by a link without a network never played, and has not even a name.
        val last = if (hasVideo) null else sessions.last()?.takeIf { it.queue.current?.title?.isNotEmpty() == true }
        // Something may have been started while the file was read.
        if (last != null && !hasVideo) {
            _state.update { it.copy(audioOnly = last.audioOnly) }
            engine.loading.park(last.queue, last.positionMs)
        }
    }

    /** Writes down where the video is now. Also happens by itself every few seconds. */
    fun saveProgress() {
        if (hasVideo) engine.saveProgress()
    }

    // Picture, sound, subtitles, speed

    /** Only for the current video. Null goes back to automatic. */
    fun setQuality(option: QualityOption?) =
        if (option == null) setQualityMode(QualityMode.AUTO) else engine.tracks.setQuality(option)

    /** Only for the current video. */
    fun setQualityMode(mode: QualityMode) = engine.tracks.setQualityMode(mode)

    /** The most lines worth loading while the player is small, or null when it has its full size. */
    fun setVideoSizeLimit(maxLines: Int?) {
        windowLines = maxLines
        if (lazyEngine.isInitialized()) engine.tracks.windowLines = maxLines
    }

    fun setAudio(option: AudioOption) {
        engine.tracks.setAudio(option)
        scope.launch { settings.update { it.copy(audioLanguage = option.language) } }
    }

    /** Has YouTube translate the captions of this video, see [PlaybackState.translation]. Null goes back to its own ones. */
    fun translateCaptions(language: String?) = engine.translator.translate(language)

    /** Null turns subtitles off. A channel with a choice of its own keeps the new one for itself. */
    fun setSubtitle(option: SubtitleOption?) {
        engine.translator.cancel()
        engine.tracks.setSubtitle(option)
        val video = state.value.video
        scope.launch {
            val ofChannel = video != null && channelSettings.get(video.channelId)?.subtitles != null
            if (ofChannel) channelSettings.update(video.channelId, video.channelName) { it.copy(subtitles = option != null) }
            settings.update {
                it.copy(
                    subtitlesEnabled = if (ofChannel) it.subtitlesEnabled else option != null,
                    subtitleLanguage = option?.language ?: it.subtitleLanguage,
                )
            }
        }
    }

    /** From 0.25 to 4, until the player is closed. A channel that has its own speed keeps the new one for itself. */
    fun setSpeed(speed: Float) {
        engine.speed.set(speed)
        engine.wakeTicks()
    }

    /** In half tones, for this video. */
    fun setPitch(halfTones: Int) = engine.speed.setPitch(halfTones)

    /** Plays faster as long as a finger is held down. */
    fun holdSpeed(on: Boolean) {
        engine.speed.hold(on)
        engine.wakeTicks()
    }

    fun setMuted(muted: Boolean) = engine.setMuted(muted)

    /** Stays until the player is closed, like the speed. */
    fun setRepeatMode(mode: RepeatMode) {
        if (!hasVideo) return
        _state.update { it.copy(repeatMode = mode) }
        engine.autoplay.update()
    }

    /** Stops downloading the picture, for listening with the screen off. */
    fun setAudioOnly(enabled: Boolean) {
        if (!hasVideo) return
        _state.update { it.copy(audioOnly = enabled) }
        engine.updatePicture()
        sessions.save()
    }

    /** Someone who chose to only listen expects the sound to go on, whatever the setting for videos is. */
    val playsInBackground: Boolean
        get() = state.value.audioOnly || settings.current.backgroundMode != BackgroundMode.STOP

    /** Used while nothing is visible; does not change what the user chose. */
    fun setInBackground(background: Boolean) {
        inBackground = background
        if (lazyEngine.isInitialized()) engine.inBackground = background
    }

    // Moving within the video

    fun seekBy(deltaMs: Long) = engine.seeking.by(deltaMs)

    /**
     * While the seek bar is dragged: shows the picture at this position if it has been loaded already. Nothing
     * is downloaded before [finishScrub] or [cancelScrub].
     */
    fun scrub(positionMs: Long) = engine.seeking.scrub(positionMs)

    fun finishScrub(positionMs: Long) = engine.seeking.finishScrub(positionMs)

    /** Goes back to where the video was before the seek bar was touched. */
    fun cancelScrub() = engine.seeking.cancelScrub()

    /** Repeats the part between two positions of the current video, which has to last a second at least. */
    fun setLoop(startMs: Long, endMs: Long) {
        engine.seeking.setLoop(startMs, endMs)
        engine.wakeTicks()
    }

    fun clearLoop() = engine.clearLoop()

    fun skip(segment: SkipSegment) = engine.segments.skip(segment)

    fun undoSkip() = engine.segments.undo()

    /** How far behind the live picture the viewer is; null if the video is not live. */
    val liveDistanceMs: Long? get() = engine.seeking.liveDistanceMs

    val isAtLiveEdge: Boolean get() = engine.seeking.isAtLiveEdge

    fun goLive() = engine.seeking.goLive()

    // Sleep timer and reminders

    /** Null switches it off. */
    fun setSleepTimer(minutes: Int?) {
        if (minutes == null) engine.sleepTimer.cancel() else engine.sleepTimer.start(minutes)
        engine.autoplay.update()
    }

    /** Without a running timer this starts one. */
    fun extendSleepTimer(minutes: Int) {
        engine.sleepTimer.extend(minutes)
        engine.autoplay.update()
    }

    fun sleepAtEndOfVideo() = engine.sleepTimer.atEndOfVideo()

    /** Goes on playing. @param snooze asks again in a few minutes */
    fun dismissReminder(snooze: Boolean) = engine.dismissReminder(snooze)

    private companion object {
        const val RESTART_THRESHOLD_MS = 5_000L
        const val UNDO_STOP_MS = 12_000L
    }
}
