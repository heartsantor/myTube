package io.github.heartsantor.mytube.player

import android.net.Network as AndroidNetwork
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import io.github.heartsantor.mytube.data.local.ChannelSettingsEntity
import io.github.heartsantor.mytube.data.remote.NotStartedException
import io.github.heartsantor.mytube.model.Video
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Gets a video into the player and keeps it there: looks it up, asks for new links when the old ones have
 * expired, waits for the network, and goes past videos that cannot be played.
 *
 * @param leave ends everything that belongs to the video so far
 * @param begin is told the settings of the channel just before the player gets a video
 * @param showWithoutPage is given the video when it plays, but nothing else about it could be loaded
 * @param show is given the video once the player has it, and runs until the next one starts
 * @param nextInQueue where to go on when a video cannot be played
 * @param usePlainCodec chooses a codec that plays everywhere, or returns false if that did not help
 * @param isVisible whether somebody can see the app
 */
@OptIn(UnstableApi::class)
internal class VideoLoading(
    private val player: ExoPlayer,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<PlaybackState>,
    private val preparer: VideoPreparer,
    private val joined: JoinedStreams,
    private val nextVideo: NextVideo,
    private val mediaSources: MediaSources,
    private val network: Network,
    private val playStart: PlayStart,
    private val leave: () -> Unit,
    private val begin: (ChannelSettingsEntity?) -> Unit,
    private val showWithoutPage: (Video) -> Unit,
    private val show: suspend (PreparedVideo) -> Unit,
    private val nextInQueue: () -> PlayQueue?,
    private val usePlainCodec: () -> Boolean,
    private val isVisible: () -> Boolean,
) {
    private var videoJob: Job? = null
    /** Waits to try again or to skip a video that does not play. */
    private var waitJob: Job? = null
    /** The video is shown in the small player, but nothing has been asked from YouTube yet. */
    var isParked = false
        private set
    private var recoveries = 0
    private var recoveredAt = 0L
    private var recoveredOver: AndroidNetwork? = null
    private var networkRetries = 0
    private var skipsInARow = 0
    /** Where the video was when it failed. An empty player no longer knows. */
    private var failedAtMs = 0L
    /** The links that are still known have stopped to work. */
    private var needsNewLinks = false

    /** Also right while nothing is in the player after a failure. */
    val positionMs: Long get() = maxOf(player.currentPosition, failedAtMs)

    /** @param startMs null continues where the user stopped last time */
    fun start(queue: PlayQueue, startMs: Long? = null, paused: Boolean = false) {
        val video = queue.current ?: return
        end()
        state.update { it.startingWith(queue) }
        load(video, startMs, paused)
    }

    /** The player has gone on to a prepared video by itself. */
    fun continueWith(queue: PlayQueue, prepared: PreparedVideo) {
        end()
        state.update { it.startingWith(queue) }
        begin(prepared.channel)
        videoJob = scope.launch { show(prepared) }
    }

    /** Shows a queue without loading anything. It waits until somebody presses play. */
    fun park(queue: PlayQueue, positionMs: Long) {
        val video = queue.current ?: return
        end()
        nextVideo.clear()
        state.update { it.startingWith(queue) }
        player.stop()
        player.playWhenReady = false
        player.setMediaSource(mediaSources.pending(video), positionMs)
        isParked = true
    }

    fun loadParked() {
        if (isParked) reload()
    }

    fun retry() {
        recoveries = 0
        networkRetries = 0
        needsNewLinks = true
        reload(paused = false)
    }

    private fun end() {
        leave()
        videoJob?.cancel()
        waitJob?.cancel()
        recoveries = 0
        networkRetries = 0
        failedAtMs = 0
        needsNewLinks = false
        isParked = false
    }

    /** Leaves the player empty. */
    fun stop() {
        end()
        nextVideo.clear()
        emptyPlayer()
    }

    private fun emptyPlayer() {
        player.stop()
        player.clearMediaItems()
    }

    private fun reload(paused: Boolean = !player.playWhenReady) {
        val video = state.value.video ?: return
        load(video, positionMs.takeIf { it > 0 && !video.isLive }, paused)
    }

    private fun load(video: Video, startMs: Long?, paused: Boolean) {
        playStart.begin(video.id)
        videoJob?.cancel()
        waitJob?.cancel()
        isParked = false
        failedAtMs = 0
        hold(video, startMs ?: 0)
        player.playWhenReady = !paused
        state.update {
            it.copy(
                loading = true, error = null, skipAtMs = null, opensAtMs = null,
                ended = false, upNext = null, offeredSkip = null, pageFailed = false,
            )
        }
        val early = if (startMs == null) nextVideo.take(video.id) else null.also { nextVideo.clear() }
        videoJob = scope.launch {
            var begun = false
            fun begin(source: MediaSource, channel: ChannelSettingsEntity?, from: Long) {
                if (begun) return
                begun = true
                playStart.mark("streams")
                this@VideoLoading.begin(channel)
                // Without a position a live stream starts at its live end.
                if (from > 0) player.setMediaSource(source, from) else player.setMediaSource(source)
                player.prepare()
            }

            val prepared = try {
                early?.await() ?: preparer.prepare(video, startMs, needsNewLinks) { launch { begin(it.early.source, it.channel, it.startMs) } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not load ${video.id}", e)
                if (!begun) return@launch fail(e.toPlaybackError(), (e as? NotStartedException)?.video)
                // What plays already goes on.
                showWithoutPage(video)
                return@launch loadPage(video, PAGE_RETRIES_MS)
            }
            playStart.mark("page")
            needsNewLinks = false
            begin(prepared.loaded.source, prepared.channel, prepared.startMs)
            describe(prepared.loaded.video)
            show(prepared)
        }
    }

    fun retryPage() {
        val video = state.value.video?.takeIf { state.value.pageFailed } ?: return
        videoJob?.cancel()
        videoJob = scope.launch { loadPage(video, listOf(0)) }
    }

    /** Gets what is missing while the video plays already. Without it nothing is skipped and no suggestion follows. */
    private suspend fun loadPage(video: Video, pausesMs: List<Long>) {
        state.update { it.copy(pageFailed = false) }
        for (pause in pausesMs) {
            delay(pause)
            val prepared = try {
                preparer.prepare(video, startMs = 0)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not load the page of ${video.id}", e)
                continue
            }
            describe(prepared.loaded.video)
            return show(prepared)
        }
        state.update { it.copy(pageFailed = true) }
        network.awaitNewConnection()
        loadPage(video, PAGE_RETRIES_MS)
    }

    /** A video opened from a link had no title when it began. */
    private fun describe(video: Video) {
        val index = player.currentMediaItemIndex
        val old = player.currentMediaItem ?: return
        val new = mediaSources.describe(old, video)
        if (new != old) player.replaceMediaItem(index, new)
    }

    /**
     * Keeps the player busy while it has to wait. An empty player would end the media service and let the
     * device sleep, and with the screen off the next video might then never start.
     */
    private fun hold(video: Video, positionMs: Long) {
        player.setMediaSource(mediaSources.pending(video), positionMs)
        player.prepare()
    }

    // When something fails

    fun onReady() {
        networkRetries = 0
        skipsInARow = 0
    }

    /** @param planned the start may have been moved since the video was seen in a list, and after a link nothing else is known */
    private fun fail(error: PlaybackError, planned: Video? = null) {
        val video = state.value.video?.let { if (planned == null) it else it.completedBy(planned) } ?: return
        nextVideo.clear()
        failedAtMs = player.currentPosition
        val now = System.currentTimeMillis()
        val opensAt = video.publishedAt?.takeIf { error == PlaybackError.UPCOMING && nextTry(it, now) != null }
        state.update { it.with(it.playQueue.replaceCurrent(video)).copy(video = video, loading = false, error = error, opensAtMs = opensAt) }
        val next = nextInQueue()
        when {
            error == PlaybackError.NETWORK -> {
                hold(video, player.currentPosition)
                waitJob = scope.launch {
                    val pause = NETWORK_RETRIES_MS.getOrNull(networkRetries)
                    if (pause != null && network.connection != null) delay(pause) else network.awaitNewConnection()
                    networkRetries++
                    reload()
                }
            }
            error.isOnlyThisVideo && next != null && skipsInARow < MAX_SKIPS -> {
                skipsInARow++
                hold(video, 0)
                state.update { it.copy(skipAtMs = now + SKIP_AFTER_MS) }
                waitJob = scope.launch {
                    delay(SKIP_AFTER_MS)
                    start(next, paused = !player.playWhenReady)
                }
            }
            else -> giveUp()
        }
    }

    fun cancelSkip() {
        if (state.value.skipAtMs == null) return
        waitJob?.cancel()
        state.update { it.copy(skipAtMs = null) }
        giveUp()
    }

    /** Only a planned video is tried again, when it should have started. */
    private fun giveUp() {
        emptyPlayer()
        val tryAt = state.value.opensAtMs?.let { nextTry(it, System.currentTimeMillis()) } ?: return
        waitJob = scope.launch {
            // Time does not pass for delay() while the device sleeps, so it is checked again from time to time.
            while (System.currentTimeMillis() < tryAt) delay(10_000)
            // It must not surprise somebody who has left the app long ago.
            if (isVisible()) reload() else park(state.value.playQueue, positionMs = 0)
        }
    }

    fun recover(error: PlaybackException) {
        val now = SystemClock.elapsedRealtime()
        // On another network the links have to be new, however often that happens on the way home.
        if (now - recoveredAt > FORGET_RECOVERIES_MS || network.connection?.network != recoveredOver) recoveries = 0
        when {
            error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> {
                player.seekToDefaultPosition()
                player.prepare()
            }
            // The network has been away for so long that keeping the device awake makes no sense any more.
            // The video still comes back with it, but does not surprise anybody by playing.
            error.errorCode == PlaybackException.ERROR_CODE_TIMEOUT && state.value.error == PlaybackError.NETWORK -> {
                player.pause()
                emptyPlayer()
            }
            recoveries >= MAX_RECOVERIES -> fail(error.toPlaybackError())
            error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS &&
                joined.onRefused(state.value.video?.id.orEmpty(), error.link) -> reload()
            // Stream links expire after a few hours. Asking for fresh ones fixes that, but only once.
            error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> {
                if (recoveries > 0 && now - recoveredAt < FRESH_LINKS_MS) return fail(error.toPlaybackError())
                countRecovery(now)
                needsNewLinks = true
                reload()
            }
            error.errorCode in PASSING_ERRORS || (error.errorCode in DECODER_ERRORS && usePlainCodec()) -> {
                countRecovery(now)
                player.prepare()
            }
            else -> fail(error.toPlaybackError())
        }
    }

    private fun countRecovery(now: Long) {
        recoveries++
        recoveredAt = now
        recoveredOver = network.connection?.network
    }

    private companion object {
        const val TAG = "VideoLoading"
        const val SKIP_AFTER_MS = 5_000L
        /** If nothing in a long list plays, there is another reason. */
        const val MAX_SKIPS = 5
        const val MAX_RECOVERIES = 2
        val FRESH_LINKS_MS = TimeUnit.MINUTES.toMillis(10)
        val FORGET_RECOVERIES_MS = TimeUnit.MINUTES.toMillis(30)
        /** For a network that is there but does not answer. Afterwards only another connection is worth a try. */
        val NETWORK_RETRIES_MS = listOf(2_000L, 5_000L, 15_000L)
        val PAGE_RETRIES_MS = listOf(3_000L, 15_000L)
        val DECODER_ERRORS = 4_000..4_999
        /** Another app needed the decoder or the sound output for a moment. */
        val PASSING_ERRORS = (5_000..5_999) + PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED
    }
}

private const val OPENS_AFTER_MS = 10_000L
private const val TRY_EVERY_MS = 60_000L
private val LATE_MS = TimeUnit.MINUTES.toMillis(30)

/** When to look whether a planned video has started. Many streams are some minutes late, but not for hours. */
internal fun nextTry(opensAt: Long, now: Long): Long? = when {
    now < opensAt -> opensAt + OPENS_AFTER_MS
    now < opensAt + LATE_MS -> now + TRY_EVERY_MS
    else -> null
}

private fun Video.completedBy(planned: Video) = copy(
    title = title.ifEmpty { planned.title },
    channelId = channelId.ifEmpty { planned.channelId },
    channelName = channelName.ifEmpty { planned.channelName },
    publishedAt = planned.publishedAt,
)
