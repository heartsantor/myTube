package io.github.heartsantor.mytube.player

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.runtime.Immutable
import androidx.media3.common.C
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.github.heartsantor.mytube.data.LibraryRepository
import io.github.heartsantor.mytube.data.WatchTime
import io.github.heartsantor.mytube.data.settings.CodecPreference
import io.github.heartsantor.mytube.data.settings.SettingsStore
import io.github.heartsantor.mytube.model.Video
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What one page of the pager shows. Position and length come from the [player]. */
@Immutable
data class ShortPage(
    val player: Player,
    /** With everything YouTube says about it once [details] are there. */
    val video: Video,
    val details: VideoDetails? = null,
    val loading: Boolean = true,
    /** False until the thumbnail can go. */
    val hasPicture: Boolean = false,
    /** False when the user has paused it. */
    val playing: Boolean = false,
    val error: PlaybackError? = null,
    /** How often it has been played to its end. */
    val rounds: Int = 0,
    /** Width of the picture divided by its height; null until it is known. */
    val shape: Float? = null,
    val captions: List<SubtitleOption> = emptyList(),
)

/** What the user has chosen for all Shorts, until the screen is closed. */
@Immutable
data class ShortsChoices(
    val speed: Float = 1f,
    val muted: Boolean = false,
    val quality: QualityMode = QualityMode.AUTO,
    /** Null as long as the settings decide. */
    val captions: Boolean? = null,
    val captionLanguage: String? = null,
)

/**
 * Two players for short videos: one for the page on the screen, the other gets the next one ready, so that it
 * starts with the swipe. Belongs to one screen, which has to call [release] when it goes away.
 */
@OptIn(UnstableApi::class)
class ShortsPlayers internal constructor(
    private val context: Context,
    private val loader: StreamLoader,
    private val library: LibraryRepository,
    private val watchTime: WatchTime,
    private val settings: SettingsStore,
    private val network: Network,
    private val scope: CoroutineScope,
    private val stopMainPlayer: () -> Unit,
) {
    private class Parked(val videoId: String, val positionMs: Long, val playing: Boolean)

    private val _pages = MutableStateFlow<Map<String, ShortPage>>(emptyMap())
    /** By the id of the video. Pages further away have no entry and show their thumbnail. */
    val pages: StateFlow<Map<String, ShortPage>> = _pages.asStateFlow()

    private val _choices = MutableStateFlow(ShortsChoices())
    val choices: StateFlow<ShortsChoices> = _choices.asStateFlow()

    private val displayLines = displayLines(context)
    private var slots = newSlots()
    private var current: Slot? = null
    private var neighbours: Job? = null
    private var parked: Parked? = null
    private var looping = true
    private var session: MediaSession? = null
    /** Shorts at which a decoder has failed. One may be chance, but after a second one the next would fail as well. */
    private var decoderFailures = 0
    /** This device has turned out to have no decoder for a second video. */
    private var onlyOne = false

    /**
     * To be called when a page has come to rest, and when the list has changed. Plays the page and prepares the
     * one after it.
     */
    fun show(videos: List<Video>, index: Int) {
        val video = videos.getOrNull(index) ?: return
        val wanted = listOfNotNull(video, videos.getOrNull(index + 1))
        neighbours?.cancel()
        if (current?.video?.id != video.id) {
            stopMainPlayer()
            val before = parked?.takeIf { it.videoId == video.id }
            parked = null
            val moved = current != null
            current?.leave()
            if (onlyOne) slots.forEach(Slot::clear)
            current = assign(wanted, video).also {
                connectKeys(it.player)
                it.enter(before?.positionMs ?: 0, before?.playing ?: true, moved)
            }
        }
        if (onlyOne) return
        neighbours = scope.launch {
            // Somebody who swipes on quickly only needs the page where they stop.
            delay(NEIGHBOURS_AFTER_MS)
            // Until it runs, the video on the screen gets the whole connection.
            pages.first { it[video.id]?.run { hasPicture && playing } == true }
            for (next in wanted.drop(1)) assign(wanted, next).prepare()
        }
    }

    /** Without a session of its own, the button of a headset would start the video that waits in the small player. */
    private fun connectKeys(player: Player) {
        val open = session
        if (open != null) open.player = player
        else session = MediaSession.Builder(context, player)
            // Two screens with Shorts can overlap for a moment, and no two sessions may have the same name.
            .setId(UUID.randomUUID().toString())
            .setBitmapLoader(NoPictures)
            .build()
    }

    /** Gives [video] a player that none of the [wanted] ones needs. */
    private fun assign(wanted: List<Video>, video: Video): Slot {
        val slot = slots.find { it.video?.id == video.id }
            ?: slots.first { slot -> wanted.none { it.id == slot.video?.id } }
        if (slot.video?.id != video.id) slot.assign(video)
        return slot
    }

    /** Gives the decoder of the prepared Short back, because the main player starts while a Short is paused here. */
    fun makeRoom() {
        neighbours?.cancel()
        slots.filter { it !== current }.forEach(Slot::clear)
    }

    fun play() {
        stopMainPlayer()
        current?.player?.play()
    }

    fun pause() {
        current?.player?.pause()
    }

    fun togglePlay() = if (current?.player?.playWhenReady == true) pause() else play()

    fun seekTo(positionMs: Long) {
        current?.player?.seekTo(positionMs)
    }

    /** Shows the picture at [positionMs] while a finger looks for a place. Further on, every step would be a download. */
    fun scrub(positionMs: Long) {
        val player = current?.player ?: return
        player.isScrubbingModeEnabled = true
        if (positionMs <= player.bufferedPosition) player.seekTo(positionMs)
    }

    /** @param positionMs null when the finger has changed its mind */
    fun finishScrub(positionMs: Long?) {
        val player = current?.player ?: return
        player.isScrubbingModeEnabled = false
        if (positionMs != null) player.seekTo(positionMs)
    }

    /** Plays faster as long as a finger is held down. */
    fun holdSpeed(on: Boolean) {
        current?.player?.setPlaybackSpeed(if (on) settings.current.holdSpeed else choices.value.speed)
    }

    fun setSpeed(speed: Float) {
        _choices.update { it.copy(speed = speed) }
        current?.player?.setPlaybackSpeed(speed)
    }

    fun setMuted(muted: Boolean) {
        _choices.update { it.copy(muted = muted) }
        current?.applyVolume()
    }

    fun setQuality(mode: QualityMode) {
        _choices.update { it.copy(quality = mode) }
        slots.forEach(Slot::applyLimit)
    }

    /** Null turns captions off. The ones after this get the same language, if they have it. */
    fun setCaptions(option: SubtitleOption?) {
        _choices.update { it.copy(captions = option != null, captionLanguage = option?.language ?: it.captionLanguage) }
        slots.forEach { it.applyTracks(if (it === current) option else null) }
    }

    /** Without this a video stops at its end and [ShortPage.rounds] tells that it is time for the next one. */
    fun setLooping(looping: Boolean) {
        this.looping = looping
        current?.applyLooping()
    }

    fun retry() {
        current?.let { it.enter(it.player.currentPosition) }
    }

    /** Stores how far the video is, and how long it has been watched. */
    fun save() {
        current?.save()
    }

    /** Frees everything while nobody sees the page. [show] then goes on where this one was. */
    fun park() {
        val player = current?.player ?: return
        parked = current?.video?.let { Parked(it.id, player.currentPosition, player.playWhenReady) }
        release()
    }

    fun release() {
        neighbours?.cancel()
        current?.leave()
        current = null
        session?.release()
        session = null
        slots.forEach(Slot::release)
        slots = newSlots()
    }

    /** Their players come into being when they are needed. */
    private fun newSlots() = List(2) { Slot() }

    private fun qualityLimit() = settings.current.let { s ->
        qualityLimit(
            mode = choices.value.quality,
            fixed = null,
            settingLines = if (network.isMetered) s.maxHeightMobile else s.maxHeightWifi,
            displayLines = displayLines,
            windowLines = null,
            saveData = s.dataSaver && network.isMetered,
        )
    }

    private inner class Slot : Player.Listener {
        private val lazyPlayer = lazy { smallPlayer(context, audioFocus = true) { limit }.also { it.addListener(this) } }
        val player by lazyPlayer
        private val recorder by lazy { WatchRecorder(player, library, watchTime, scope) }
        /** Found out once per video, because the player asks for it all the time and on its own thread. */
        @Volatile private var limit = QualityLimit()
        private var job: Job? = null
        private var waiting: Job? = null
        /** The first attempt to play this video has failed. */
        private var secondTry = false
        var video: Video? = null
            private set

        fun assign(next: Video) {
            clear()
            video = next
            _pages.update { it + (next.id to ShortPage(player, next)) }
        }

        fun clear() {
            job?.cancel()
            job = null
            waiting?.cancel()
            secondTry = false
            video?.let { old -> _pages.update { it - old.id } }
            video = null
            if (!lazyPlayer.isInitialized()) return
            player.playWhenReady = false
            player.stop()
            player.clearMediaItems()
        }

        /** Starts only once; what has been loaded before is there at once. */
        private fun load(positionMs: Long = 0, afterMs: Long = 0) {
            val video = video ?: return
            if (job != null) return
            change { it.copy(loading = true, error = null) }
            applyLimit()
            applyTracks()
            job = scope.launch {
                try {
                    delay(afterMs)
                    if (afterMs > 0 && current !== this@Slot) {
                        // Only passed on the way to another one.
                        job = null
                        return@launch
                    }
                    val loaded = loader.load(video, known = if (secondTry) null else loader.known(video.id))
                    // Without a position a live video starts at its live end.
                    if (positionMs > 0 && !loaded.video.isLive) player.setMediaSource(loaded.source, positionMs)
                    else player.setMediaSource(loaded.source)
                    player.prepare()
                    // Everything in this player counts as a short video in the history and the statistics. The
                    // upright picture of the list fits better than the wide one that comes with the video.
                    val full = loaded.video.copy(isShort = true, thumbnail = video.thumbnail ?: loaded.video.thumbnail)
                    this@Slot.video = full
                    change { it.copy(video = full, details = loaded.details) }
                    if (current === this@Slot) recorder.start(full)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Could not load ${video.id}", e)
                    fail(e.toPlaybackError())
                }
            }
        }

        private fun fail(error: PlaybackError) {
            // The next attempt has to ask again.
            job = null
            change { it.copy(loading = false, error = error) }
            if (error == PlaybackError.NETWORK && current === this) {
                waiting?.cancel()
                waiting = scope.launch {
                    network.awaitNewConnection()
                    load(player.currentPosition)
                }
            }
        }

        /** Gets everything ready without playing. */
        fun prepare() {
            // What could not be loaded is asked for again when it is on the screen, not with every change of the list.
            if (pages.value[video?.id]?.error != null) return
            // It may have been watched a moment ago.
            if (player.currentPosition > 0) player.seekToDefaultPosition()
            load()
        }

        /** @param swiped there may be another swipe in a moment, so YouTube is not asked at once */
        fun enter(positionMs: Long = 0, play: Boolean = true, swiped: Boolean = false) {
            val video = video ?: return
            load(positionMs, if (swiped) SWIPING_ON_MS else 0)
            applyVolume()
            applyLooping()
            player.setPlaybackSpeed(choices.value.speed)
            recorder.start(video)
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
            player.playWhenReady = play
        }

        fun leave() {
            waiting?.cancel()
            // Seen once to its end, it has been watched, no matter where the next round was.
            val seen = video?.let { pages.value[it.id] }?.rounds ?: 0
            recorder.finish(player.duration.takeIf { seen > 0 && it != C.TIME_UNSET })
            change { it.copy(rounds = 0) }
            player.pause()
            player.isScrubbingModeEnabled = false
        }

        fun save() = recorder.save()

        fun applyVolume() {
            player.volume = if (choices.value.muted) 0f else 1f
        }

        fun applyLooping() {
            player.repeatMode = if (looping) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        }

        fun applyLimit() {
            limit = qualityLimit()
        }

        /** @param caption the exact captions to show; otherwise the language decides */
        fun applyTracks(caption: SubtitleOption? = null) {
            if (video == null) return
            val s = settings.current
            val chosen = choices.value
            val codec = if (secondTry || decoderFailures > 1) CodecPreference.AVC else s.codec
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .clearOverrides()
                .setPreferredVideoMimeTypes(*VideoCodecs.order(codec).toTypedArray())
                .setPreferredAudioLanguage(s.audioLanguage)
                .setPreferredTextLanguage(chosen.captionLanguage ?: s.subtitleLanguage ?: Locale.getDefault().language)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !(chosen.captions ?: s.subtitlesEnabled))
                .apply { caption?.let { addOverride(TrackSelectionOverride(it.group, 0)) } }
                .build()
        }

        fun release() {
            clear()
            if (lazyPlayer.isInitialized()) player.release()
        }

        private fun change(block: (ShortPage) -> ShortPage) {
            val id = video?.id ?: return
            _pages.update { pages -> pages[id]?.let { pages + (id to block(it)) } ?: pages }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState != Player.STATE_IDLE) change { it.copy(loading = playbackState == Player.STATE_BUFFERING) }
            if (playbackState == Player.STATE_ENDED) change { it.copy(rounds = it.rounds + 1) }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = change { it.copy(playing = playWhenReady) }

        override fun onIsPlayingChanged(isPlaying: Boolean) = recorder.onPlayingChanged(isPlaying)

        override fun onRenderedFirstFrame() = change { it.copy(hasPicture = true) }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width == 0 || videoSize.height == 0) return
            change { it.copy(shape = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height) }
        }

        override fun onTracksChanged(tracks: Tracks) = change { it.copy(captions = subtitleOptions(tracks)) }

        override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
            if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) change { it.copy(rounds = it.rounds + 1) }
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.w(TAG, "Short stopped: ${error.errorCodeName}", error)
            val noDecoder = error.errorCode in NO_DECODER && slots.all { it.video != null }
            if (noDecoder) onlyOne = true
            // Perhaps it plays when it is on the screen, so it is not given up yet.
            if (current !== this) return clear()
            val otherStream = loader.joined.onRefused(video?.id.orEmpty(), error.link)
            if (!noDecoder && !otherStream) {
                val reason = error.toPlaybackError()
                if (secondTry || reason == PlaybackError.NETWORK) return fail(reason)
                // Once more with new addresses and with the codec that plays everywhere.
                secondTry = true
                if (error.errorCode in DECODER_ERRORS) decoderFailures++
            }
            makeRoom()
            job = null
            load(player.currentPosition)
        }
    }

    private companion object {
        const val TAG = "ShortsPlayers"
        const val NEIGHBOURS_AFTER_MS = 700L
        const val SWIPING_ON_MS = 150L
        val DECODER_ERRORS = 4_000..4_999
        val NO_DECODER = setOf(
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED,
        )
    }

    /** Nothing shows a picture for this session, so none is downloaded for it. */
    private object NoPictures : BitmapLoader {
        override fun supportsMimeType(mimeType: String) = false
        override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = Futures.immediateFailedFuture(UnsupportedOperationException())
        override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> = Futures.immediateFailedFuture(UnsupportedOperationException())
        override fun loadBitmapFromMetadata(metadata: MediaMetadata): ListenableFuture<Bitmap>? = null
    }
}
