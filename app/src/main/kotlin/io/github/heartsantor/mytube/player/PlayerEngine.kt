package io.github.heartsantor.mytube.player

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import io.github.heartsantor.mytube.data.ChannelSettings
import io.github.heartsantor.mytube.data.ContentFilter
import io.github.heartsantor.mytube.data.LibraryRepository
import io.github.heartsantor.mytube.data.WatchTime
import io.github.heartsantor.mytube.data.remote.TranscriptCue
import io.github.heartsantor.mytube.data.remote.VideoMarks
import io.github.heartsantor.mytube.data.settings.SettingsStore
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * The player with everything that watches over it while a video plays. Each part does one task; this class
 * tells them what has happened. Creating it takes a moment, so that waits until somebody wants to watch.
 */
@OptIn(UnstableApi::class)
internal class PlayerEngine(
    context: Context,
    preparer: VideoPreparer,
    joined: JoinedStreams,
    mediaSources: MediaSources,
    watchTime: WatchTime,
    filter: () -> ContentFilter,
    private val library: LibraryRepository,
    private val channelSettings: ChannelSettings,
    private val settings: SettingsStore,
    private val network: Network,
    private val reminders: Reminders,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<PlaybackState>,
    private val sessions: SessionKeeper,
    translate: suspend (videoId: String, language: String, from: String?) -> List<TranscriptCue>?,
    private val onSleep: () -> Unit,
) {
    private val limit = AtomicReference(QualityLimit())
    private val deviceVolumeIsOff = context.volumeIsOff()
    private val loadControl = MainLoadControl(context)
    private val stableVolume = StableVolume()
    val player: ExoPlayer = mainPlayer(context, loadControl, stableVolume, limit::get)

    val tracks = TrackControl(context, player, limit, state, settings, network)
    val translator = CaptionTranslator(scope, state, translate, tracks::applySettings)
    val speed = SpeedControl(player, scope, state, settings, channelSettings)
    val segments = SegmentSkipper(player, scope, state) { settings.current.actionFor(it) }
    val seeking = Seeking(player, state)
    val sleepTimer = SleepTimer(
        scope, state, System::currentTimeMillis, ::fadeTo,
        waitsForEnd = { settings.current.sleepAfterVideo && player.isPlaying && state.value.video?.isLive == false },
        onWait = {
            // A part that repeats would never let it end.
            clearLoop()
            autoplay.update()
        },
        onSleep = {
            player.pause()
            onSleep()
        },
    )
    private val recorder = WatchRecorder(player, library, watchTime, scope)
    private val playStart = PlayStart(network)
    private val nextVideo = NextVideo(player, scope, preparer)
    val autoplay = Autoplay(player, scope, state, settings, network, library, filter, nextVideo) { queue, paused ->
        start(queue, paused = paused)
    }
    val loading = VideoLoading(
        player, scope, state, preparer, joined, nextVideo, mediaSources, network, playStart,
        leave = ::leaveVideo,
        begin = {
            tracks.setChannel(it)
            speed.setChannel(it)
        },
        // Opened from a link, it has no title, and then there is nothing to remember it by.
        showWithoutPage = { if (it.title.isNotEmpty()) recorder.start(it) },
        show = ::show,
        nextInQueue = autoplay::nextInQueue,
        usePlainCodec = tracks::usePlainCodec,
        isVisible = { !inBackground },
    )

    private var tickJob: Job? = null
    private var savedAt = 0L
    private var volume = 1f

    /** Nothing of the app can be seen. */
    var inBackground = true
        set(value) {
            field = value
            updatePicture()
        }

    init {
        player.addListener(Listener())
        scope.launch {
            state.map { it.video != null }.distinctUntilChanged().collectLatest { inUse ->
                if (!inUse) return@collectLatest
                coroutineScope {
                    launch { settings.settings.collect { applySettings() } }
                    launch { network.connections.collect { tracks.updateLimit() } }
                    launch { combine(deviceVolumeIsOff, state.map { it.muted }) { off, muted -> off || muted }.collect { tracks.silent = it } }
                }
            }
        }
    }

    private fun applySettings() {
        updatePicture()
        stableVolume.enabled = settings.current.stableVolume
        player.skipSilenceEnabled = settings.current.skipSilence
    }

    /** Loads the picture only for somebody who can see it. The parts take the newest settings into account as well. */
    fun updatePicture() {
        tracks.pictureHidden = inBackground
        loadControl.soundOnly = inBackground || state.value.audioOnly
        autoplay.visible = !inBackground
    }

    fun setMuted(muted: Boolean) {
        state.update { it.copy(muted = muted) }
        fadeTo(volume)
    }

    private fun fadeTo(volume: Float) {
        this.volume = volume
        player.volume = if (state.value.muted) 0f else volume
    }

    fun start(queue: PlayQueue, startMs: Long? = null, paused: Boolean = false) {
        loading.start(queue, startMs, paused)
        autoplay.update()
        sessions.save()
    }

    /** Closes the player. Everything that was chosen for this session ends with it. */
    fun stop() {
        loading.stop()
        sleepTimer.cancel()
        speed.usual = 1f
        state.value = PlaybackState()
        fadeTo(1f)
        autoplay.update()
    }

    /** Ends everything that belongs to the current video. */
    private fun leaveVideo() {
        recorder.finish()
        autoplay.cancelCountdown()
        segments.reset()
        seeking.stopScrubbing()
        translator.cancel()
        tracks.leaveVideo()
        speed.leaveVideo()
    }

    /** The player has this video now. Shows its page and takes care of it until the next one starts. */
    private suspend fun show(prepared: PreparedVideo) = coroutineScope {
        val video = prepared.loaded.video
        val details = prepared.loaded.details
        state.update { it.with(it.playQueue.replaceCurrent(video)).copy(video = video, details = details, pageFailed = false) }
        recorder.start(video)
        // Before this only the id may have been known.
        sessions.save()
        launch {
            channelSettings.observe(video.channelId).collect { channel ->
                tracks.setChannel(channel)
                speed.setChannel(channel)
            }
        }
        launch {
            combine(channelSettings.observe(video.channelId), settings.settings) { channel, general -> channel?.sponsorBlock ?: general.sponsorBlock }
                .distinctUntilChanged().collectLatest { wanted ->
                    val found = if (wanted) prepared.marks() else VideoMarks()
                    state.update { it.copy(marks = found) }
                    wakeTicks()
                }
        }
        launch {
            // A video that was left at once says nothing about what the user likes.
            delay(LEARN_AFTER_MS)
            library.learnFrom(details.related)
        }
    }

    /** The player has moved on to the prepared video without stopping. */
    private fun onNextStarted(oldEndMs: Long) {
        val queue = nextVideo.queue ?: return
        val prepared = nextVideo.takeJoined() ?: return
        recorder.finish(oldEndMs)
        loading.continueWith(queue, prepared)
        autoplay.askIfStillWatching()
        sessions.save()
    }

    private fun onEnded() {
        recorder.save()
        // The jump back can come too late, for example when the device was busy.
        state.value.loop?.let { return player.seekTo(it.startMs) }
        sessions.delete()
        val next = autoplay.nextInQueue()
        val sleeping = state.value.sleepAtEnd
        if (autoplay.onEnded()) return
        // Whoever fell asleep finds the next video the day after.
        if (sleeping && next != null) sessions.saveNext(next)
        state.update { it.copy(sleepAtEnd = false) }
        autoplay.update()
    }

    fun saveProgress() {
        recorder.save()
        if (!loading.isParked) sessions.save()
    }

    fun dismissReminder(snooze: Boolean) {
        val reminder = state.value.reminder ?: return
        reminders.dismiss(reminder, snooze, System.currentTimeMillis())
        state.update { it.copy(reminder = null) }
        player.play()
    }

    private fun checkReminders() {
        if (inBackground) return
        val now = state.value
        val neverEnds = now.video?.isLive == true || now.loop != null || now.repeatMode == RepeatMode.ONE
        val reminder = reminders.tickNow(settings.current, now.video?.id.takeUnless { neverEnds }) ?: return
        player.pause()
        state.update { it.copy(reminder = reminder) }
    }

    fun clearLoop() = state.update { it.copy(loop = null) }

    /** To be called when something has changed that is due at a certain position. */
    fun wakeTicks() {
        tickJob?.cancel()
        if (!player.isPlaying) return
        tickJob = scope.launch {
            while (isActive) delay(tick())
        }
    }

    /** Does what is due at this moment and returns for how long nothing else will be. */
    private fun tick(): Long {
        val position = player.currentPosition
        val changes = mutableListOf<Long>()
        seeking.checkLoop(position)?.let(changes::add)
        segments.check(position)?.let(changes::add)
        if (player.duration != C.TIME_UNSET && state.value.video?.isLive == false) {
            val lookup = player.duration - LOOK_UP_NEXT_MS
            if (position >= lookup) autoplay.prepareNext() else changes += lookup
        }
        checkReminders()

        val saveEvery = if (inBackground) SAVE_IN_BACKGROUND_MS else SAVE_MS
        if (SystemClock.elapsedRealtime() - savedAt >= saveEvery) {
            savedAt = SystemClock.elapsedRealtime()
            recorder.save()
            // In the background the app can end without a warning. Otherwise it is enough to save when it is left.
            if (inBackground) sessions.save()
        }
        val untilSave = savedAt + saveEvery - SystemClock.elapsedRealtime()
        val untilChange = changes.minOrNull()?.let { ((it - position) / player.playbackParameters.speed).toLong() }
        return minOf(untilChange ?: untilSave, untilSave).coerceAtLeast(SHORTEST_TICK_MS)
    }

    private inner class Listener : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady) return autoplay.cancelCountdown()
            // Pressing play answers every open question.
            dismissReminder(snooze = true)
            state.update { it.copy(stillWatching = false) }
            sleepTimer.dropIfOver()
            loading.loadParked()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            recorder.onPlayingChanged(isPlaying)
            if (isPlaying) savedAt = SystemClock.elapsedRealtime() else sessions.save()
            wakeTicks()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val waiting = playbackState == Player.STATE_BUFFERING && state.value.error == null
            state.update { it.copy(loading = waiting || (it.loading && playbackState == Player.STATE_IDLE)) }
            when (playbackState) {
                Player.STATE_IDLE -> return
                Player.STATE_ENDED -> return onEnded()
                Player.STATE_BUFFERING -> if (seeking.isAtLiveEdge) speed.caughtUp()
                Player.STATE_READY -> {
                    playStart.mark("ready")
                    if (inBackground || state.value.audioOnly) playStart.finish("sound")
                    loading.onReady()
                }
            }
            if (state.value.ended) {
                // Played again, or moved back from the end.
                autoplay.cancelCountdown()
                state.update { it.copy(ended = false) }
            }
        }

        override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
            if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                // With the same index, the video repeats.
                if (old.mediaItemIndex == new.mediaItemIndex) autoplay.askIfStillWatching() else onNextStarted(old.positionMs)
            } else if (reason == Player.DISCONTINUITY_REASON_SEEK && !seeking.isScrubbing) {
                recorder.save()
            }
            wakeTicks()
        }

        override fun onTracksChanged(tracks: Tracks) = this@PlayerEngine.tracks.showTracks(tracks)

        override fun onRenderedFirstFrame() = playStart.finish("picture")

        override fun onPlayerError(error: PlaybackException) {
            val request = (error.cause as? HttpDataSource.HttpDataSourceException)?.dataSpec
            val part = request?.run { ", ${uri.host} format ${uri.getQueryParameter("itag")} from byte $position" }.orEmpty()
            Log.w(TAG, "Playback stopped at ${player.currentPosition} ms: ${error.errorCodeName}$part", error)
            loading.recover(error)
        }
    }

    private companion object {
        const val TAG = "PlayerEngine"
        const val LEARN_AFTER_MS = 5_000L
        const val LOOK_UP_NEXT_MS = 30_000L
        const val SAVE_MS = 15_000L
        const val SAVE_IN_BACKGROUND_MS = 60_000L
        const val SHORTEST_TICK_MS = 50L
    }
}
