package io.github.heartsantor.mytube.player

import android.content.Context
import android.media.MediaCodecList
import android.net.ConnectivityManager
import android.os.Build
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import io.github.heartsantor.mytube.data.LibraryRepository
import io.github.heartsantor.mytube.data.remote.SkipSegment
import io.github.heartsantor.mytube.data.remote.SponsorBlock
import io.github.heartsantor.mytube.data.remote.YouTubeRepository
import io.github.heartsantor.mytube.data.remote.YouTubeRepository.Companion.asHtml
import io.github.heartsantor.mytube.data.settings.CodecPreference
import io.github.heartsantor.mytube.data.settings.RepeatMode
import io.github.heartsantor.mytube.data.settings.SegmentAction
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.data.settings.SettingsStore
import io.github.heartsantor.mytube.model.Chapter
import io.github.heartsantor.mytube.model.Video
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ContentNotSupportedException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException
import org.schabi.newpipe.extractor.exceptions.YoutubeMusicPremiumContentException
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.IOException
import java.util.Locale

/**
 * Owns the player and everything around it: loading, the queue, skipping segments, remembering the
 * position. It outlives the screens, so playback carries on while the user browses.
 *
 * Must only be used on the main thread.
 */
@OptIn(UnstableApi::class)
class PlaybackController(
    private val context: Context,
    private val youTube: YouTubeRepository,
    private val library: LibraryRepository,
    private val settings: SettingsStore,
    private val sponsorBlock: SponsorBlock,
    private val mediaSources: MediaSources,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    val player: ExoPlayer by lazy {
        ExoPlayer.Builder(context)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
            .apply { addListener(PlayerListener()) }
    }

    private var loadJob: Job? = null
    private var tickJob: Job? = null
    private var sleepJob: Job? = null
    private var skipNoticeJob: Job? = null
    private var recoveries = 0
    private val dismissedSegments = mutableSetOf<String>()

    // Starting and moving between videos

    fun play(video: Video, queue: List<Video> = listOf(video), startMs: Long? = null) {
        saveProgress()
        recoveries = 0
        dismissedSegments.clear()
        _state.update {
            PlaybackState(
                video = video,
                loading = true,
                queue = queue,
                queueIndex = queue.indexOfFirst { it.id == video.id }.coerceAtLeast(0),
                sleepAtMs = it.sleepAtMs,
                sleepAtEnd = it.sleepAtEnd,
                audioOnly = it.audioOnly,
            )
        }
        load(video, startMs)
    }

    fun retry() {
        val video = state.value.video ?: return
        recoveries = 0
        load(video, player.currentPosition.takeIf { it > 0 })
    }

    fun next() {
        val s = state.value
        when {
            s.hasNext -> play(s.queue[s.queueIndex + 1], s.queue)
            settings.current.repeatMode == RepeatMode.ALL && s.queue.size > 1 -> play(s.queue[0], s.queue)
            else -> nextRelated()?.let { play(it, s.queue + it) }
        }
    }

    fun previous() {
        val s = state.value
        if (player.currentPosition > RESTART_THRESHOLD_MS || !s.hasPrevious) player.seekTo(0)
        else play(s.queue[s.queueIndex - 1], s.queue)
    }

    fun playNext(video: Video) = _state.update {
        if (it.video == null) it
        else it.copy(queue = it.queue.toMutableList().apply { add(it.queueIndex + 1, video) })
    }

    fun addToQueue(video: Video) = _state.update { if (it.video == null) it else it.copy(queue = it.queue + video) }

    fun removeFromQueue(index: Int) = _state.update {
        if (index == it.queueIndex || index !in it.queue.indices) return@update it
        it.copy(
            queue = it.queue.filterIndexed { i, _ -> i != index },
            queueIndex = if (index < it.queueIndex) it.queueIndex - 1 else it.queueIndex,
        )
    }

    fun stop() {
        saveProgress()
        loadJob?.cancel()
        setSleepTimer(null)
        player.stop()
        player.clearMediaItems()
        _state.value = PlaybackState()
    }

    private fun nextRelated(): Video? {
        val s = state.value
        val seen = library.progress.value.keys + s.queue.map(Video::id)
        val hidden = library.hiddenChannels.value.map { it.channelId }.toSet()
        return s.details?.related?.firstOrNull { it.id !in seen && it.channelId !in hidden && !it.isLive && !it.isShort }
    }

    private fun load(video: Video, startMs: Long?) {
        loadJob?.cancel()
        player.stop()
        player.clearMediaItems()
        _state.update { it.copy(loading = true, error = null, offeredSkip = null) }
        loadJob = scope.launch {
            try {
                val info = youTube.stream(video.id)
                val source = StreamSources.from(info) ?: throw ContentNotSupportedException("No playable stream")
                val full = YouTubeRepository.toVideo(info).let {
                    it.copy(channelAvatar = it.channelAvatar ?: video.channelAvatar, isShort = video.isShort || it.isShort)
                }
                val details = details(info)
                val start = startMs
                    ?: if (settings.current.resumePlayback && !full.isLive) library.resumePosition(video.id) else 0

                applyPreferences(settings.current, details.portrait)
                val mediaSource = mediaSources.create(source, full)
                if (start > 0) player.setMediaSource(mediaSource, start) else player.setMediaSource(mediaSource)
                player.prepare()
                player.play()
                _state.update { it.copy(video = full, details = details) }

                launch { library.learnFrom(details.related) }
                launch { loadSegments(full) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not load ${video.id}", e)
                _state.update { it.copy(loading = false, error = e.toPlaybackError()) }
            }
        }
    }

    private suspend fun loadSegments(video: Video) {
        if (!settings.current.sponsorBlock || video.isLive) return
        // Playback must not depend on a volunteer-run server being up.
        val segments = try {
            sponsorBlock.segments(video.id)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return
        }
        _state.update { if (it.video?.id == video.id) it.copy(segments = segments) else it }
    }

    private fun details(info: StreamInfo) = VideoDetails(
        descriptionHtml = info.description.asHtml(),
        likes = info.likeCount,
        channelSubscribers = info.uploaderSubscriberCount,
        channelVerified = info.isUploaderVerified,
        category = info.category.orEmpty(),
        chapters = info.streamSegments.map { Chapter(it.title, it.startTimeSeconds * 1000L, it.previewUrl) },
        related = info.relatedItems.filterIsInstance<StreamInfoItem>().map(YouTubeRepository::toVideo),
        // Small frames are enough for the seek preview and load at once.
        frames = info.previewFrames.filter { it.frameWidth in 80..200 && it.durationPerFrame > 0 }
            .maxByOrNull { it.frameWidth },
        portrait = info.videoOnlyStreams.firstOrNull()?.let { it.height > it.width } ?: false,
        liveChat = info.liveChatContinuation.takeIf { YouTubeRepository.toVideo(info).isLive },
    )

    // Quality, sound, subtitles, speed

    private fun applyPreferences(s: Settings, portrait: Boolean) {
        val limit = if (isMetered()) s.maxHeightMobile else s.maxHeightWifi
        val max = if (limit == 0) Int.MAX_VALUE else limit
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverrides()
            .setMaxVideoSize(if (portrait) max else Int.MAX_VALUE, if (portrait) Int.MAX_VALUE else max)
            .setPreferredVideoMimeTypes(*videoMimeOrder(s.codec))
            .setPreferredAudioLanguage(s.audioLanguage)
            .setPreferredTextLanguage(s.subtitleLanguage ?: Locale.getDefault().language)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !s.subtitlesEnabled)
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, state.value.audioOnly)
            .build()
        player.setPlaybackSpeed(if (state.value.video?.isLive == true) 1f else s.speed)
    }

    /** Null goes back to automatic. */
    fun setQuality(option: QualityOption?) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            .apply { option?.let { addOverride(TrackSelectionOverride(it.group, it.index)) } }
            .build()
        updateTracks(player.currentTracks)
    }

    fun setAudio(option: AudioOption) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setOverrideForType(TrackSelectionOverride(option.group, (0 until option.group.length).toList()))
            .build()
        scope.launch { settings.update { it.copy(audioLanguage = option.language) } }
    }

    /** Null turns subtitles off. */
    fun setSubtitle(option: SubtitleOption?) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, option == null)
            .apply { option?.let { addOverride(TrackSelectionOverride(it.group, 0)) } }
            .build()
        scope.launch {
            settings.update {
                it.copy(
                    subtitlesEnabled = option != null,
                    subtitleLanguage = option?.language ?: it.subtitleLanguage,
                )
            }
        }
    }

    fun setSpeed(speed: Float) {
        player.setPlaybackSpeed(speed)
        scope.launch { settings.update { it.copy(speed = speed) } }
    }

    /** Stops downloading the picture, for listening with the screen off. */
    fun setAudioOnly(enabled: Boolean) {
        if (state.value.audioOnly == enabled) return
        _state.update { it.copy(audioOnly = enabled) }
        setVideoDisabled(enabled)
    }

    /** Used while nothing is visible; does not change what the user chose. */
    fun setInBackground(background: Boolean) = setVideoDisabled(background || state.value.audioOnly)

    private fun setVideoDisabled(disabled: Boolean) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, disabled)
            .build()
    }

    private fun isMetered(): Boolean =
        context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered ?: false

    private fun updateTracks(tracks: Tracks) {
        val overrides = player.trackSelectionParameters.overrides
        val qualities = mutableListOf<QualityOption>()
        val audio = mutableListOf<AudioOption>()
        val subtitles = mutableListOf<SubtitleOption>()
        tracks.groups.forEach { group ->
            val tg = group.mediaTrackGroup
            when (group.type) {
                C.TRACK_TYPE_VIDEO -> (0 until group.length).filter(group::isTrackSupported).forEach { i ->
                    quality(tg, i, group.getTrackFormat(i))?.let(qualities::add)
                }
                C.TRACK_TYPE_AUDIO -> if (group.isSupported) {
                    audio += AudioOption(tg, label(tg.getFormat(0)), tg.getFormat(0).language, group.isSelected)
                }
                C.TRACK_TYPE_TEXT -> if (group.isSupported) {
                    subtitles += SubtitleOption(tg, label(tg.getFormat(0)), tg.getFormat(0).language, group.isSelected)
                }
            }
        }
        qualities.sortWith(compareByDescending<QualityOption> { it.lines }.thenByDescending { it.hdr }.thenByDescending { it.fps }.thenBy { it.bitrate })
        val selected = qualities.find { q -> overrides[q.group]?.trackIndices?.contains(q.index) == true }
        _state.update {
            it.copy(
                tracks = TrackOptions(
                    qualities = qualities,
                    selectedQuality = selected,
                    // The same language comes in several codecs; one entry per language is enough.
                    audio = audio.sortedByDescending { a -> a.selected }.distinctBy { a -> a.label to a.language },
                    subtitles = subtitles,
                ),
            )
        }
    }

    private fun quality(group: TrackGroup, index: Int, format: Format): QualityOption? {
        if (format.width <= 0 || format.height <= 0) return null
        val codec = format.codecs.orEmpty()
        return QualityOption(
            group = group,
            index = index,
            lines = qualityLines(format.width, format.height),
            fps = format.frameRate.toInt(),
            hdr = DashManifest.isHdr(codec),
            codec = DashManifest.codecFamily(codec).uppercase(Locale.ROOT),
            bitrate = format.bitrate,
        )
    }

    private fun label(format: Format): String =
        format.label ?: format.language?.let { Locale.forLanguageTag(it).displayName } ?: "—"

    // Sleep timer

    fun setSleepTimer(minutes: Int?) {
        sleepJob?.cancel()
        _state.update {
            it.copy(sleepAtMs = minutes?.let { m -> System.currentTimeMillis() + m * 60_000L }, sleepAtEnd = false)
        }
        if (minutes != null) {
            sleepJob = scope.launch {
                delay(minutes * 60_000L)
                player.pause()
                _state.update { it.copy(sleepAtMs = null) }
            }
        }
    }

    fun sleepAtEndOfVideo() {
        setSleepTimer(null)
        _state.update { it.copy(sleepAtEnd = true) }
    }

    // Segments and progress, checked while playing

    fun skip(segment: SkipSegment) {
        _state.update { it.copy(offeredSkip = null) }
        player.seekTo(segment.endMs)
    }

    fun undoSkip() {
        val segment = state.value.skipped ?: return
        dismissedSegments += segment.id
        _state.update { it.copy(skipped = null) }
        player.seekTo(segment.startMs)
    }

    private fun checkSegments() {
        val position = player.currentPosition
        val current = state.value.segments.firstOrNull {
            position >= it.startMs && position < it.endMs - MIN_SKIP_MS && it.id !in dismissedSegments
        }
        val action = current?.let { settings.current.actionFor(it.category) }
        if (current != null && action == SegmentAction.SKIP) {
            player.seekTo(current.endMs)
            _state.update { it.copy(skipped = current, offeredSkip = null) }
            skipNoticeJob?.cancel()
            skipNoticeJob = scope.launch {
                delay(SKIP_NOTICE_MS)
                _state.update { it.copy(skipped = null) }
            }
            return
        }
        val offer = current.takeIf { action == SegmentAction.ASK }
        if (state.value.offeredSkip != offer) _state.update { it.copy(offeredSkip = offer) }
    }

    fun saveProgress() {
        val video = state.value.video ?: return
        if (player.mediaItemCount == 0 || player.playbackState == Player.STATE_IDLE) return
        val position = player.currentPosition
        val duration = if (video.isLive) 0 else player.duration.takeIf { it != C.TIME_UNSET } ?: return
        scope.launch { library.saveProgress(video, if (video.isLive) 0 else position, duration) }
    }

    private fun startTicking() {
        if (tickJob?.isActive == true) return
        tickJob = scope.launch {
            var ticks = 0
            while (isActive) {
                checkSegments()
                if (ticks++ % TICKS_PER_SAVE == 0) saveProgress()
                delay(TICK_MS)
            }
        }
    }

    private fun onEnded() {
        val s = state.value
        saveProgress()
        when {
            s.sleepAtEnd -> _state.update { it.copy(sleepAtEnd = false) }
            settings.current.repeatMode == RepeatMode.ONE -> {
                player.seekTo(0)
                player.play()
            }
            s.hasNext || settings.current.autoplayNext || settings.current.repeatMode == RepeatMode.ALL -> next()
        }
    }

    private inner class PlayerListener : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                startTicking()
            } else {
                tickJob?.cancel()
                saveProgress()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            _state.update { it.copy(loading = playbackState == Player.STATE_BUFFERING || (it.loading && playbackState == Player.STATE_IDLE)) }
            if (playbackState == Player.STATE_ENDED) onEnded()
        }

        override fun onTracksChanged(tracks: Tracks) = updateTracks(tracks)

        override fun onPlayerError(error: PlaybackException) {
            Log.w(TAG, "Playback stopped: ${error.errorCodeName}", error)
            val video = state.value.video ?: return
            val position = player.currentPosition
            when {
                error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> {
                    player.seekToDefaultPosition()
                    player.prepare()
                }
                // Stream links expire after a few hours. Asking for fresh ones fixes that.
                error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS && recoveries < MAX_RECOVERIES -> {
                    recoveries++
                    load(video, position)
                }
                else -> _state.update {
                    it.copy(
                        loading = false,
                        error = when (error.errorCode) {
                            in 2000..2999 -> PlaybackError.NETWORK
                            in 4000..4999 -> PlaybackError.UNSUPPORTED
                            else -> PlaybackError.UNKNOWN
                        },
                    )
                }
            }
        }
    }

    private companion object {
        const val TAG = "PlaybackController"
        const val TICK_MS = 400L
        const val TICKS_PER_SAVE = 12
        const val MIN_SKIP_MS = 500L
        const val SKIP_NOTICE_MS = 4_000L
        const val RESTART_THRESHOLD_MS = 5_000L
        const val MAX_RECOVERIES = 2

        fun Exception.toPlaybackError(): PlaybackError = when (this) {
            is AgeRestrictedContentException -> PlaybackError.AGE_RESTRICTED
            is PrivateContentException -> PlaybackError.PRIVATE
            is PaidContentException, is YoutubeMusicPremiumContentException -> PlaybackError.PAID
            is GeographicRestrictionException -> PlaybackError.NOT_IN_COUNTRY
            is SignInConfirmNotBotException, is ReCaptchaException -> PlaybackError.BOT_CHECK
            is ContentNotSupportedException -> PlaybackError.UNSUPPORTED
            is ContentNotAvailableException -> PlaybackError.UNAVAILABLE
            is IOException -> PlaybackError.NETWORK
            else -> PlaybackError.UNKNOWN
        }

        fun videoMimeOrder(codec: CodecPreference): Array<String> = when (codec) {
            CodecPreference.AV1 -> arrayOf(MimeTypes.VIDEO_AV1, MimeTypes.VIDEO_VP9, MimeTypes.VIDEO_H264)
            CodecPreference.VP9 -> arrayOf(MimeTypes.VIDEO_VP9, MimeTypes.VIDEO_H264)
            CodecPreference.AVC -> arrayOf(MimeTypes.VIDEO_H264)
            CodecPreference.AUTO -> listOf(MimeTypes.VIDEO_AV1, MimeTypes.VIDEO_VP9)
                .filter(hardwareDecoders::contains).plus(MimeTypes.VIDEO_H264).toTypedArray()
        }

        /** Newer codecs save data, but decoding them in software stutters and drains the battery. */
        val hardwareDecoders: Set<String> by lazy {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .filter { !it.isEncoder }
                .filter {
                    if (Build.VERSION.SDK_INT >= 29) it.isHardwareAccelerated
                    else !it.name.startsWith("OMX.google.") && !it.name.startsWith("c2.android.")
                }
                .flatMap { it.supportedTypes.toList() }
                .toSet()
        }
    }
}
