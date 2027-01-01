package io.github.heartsantor.mytube.player

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.chunk.MediaChunk
import androidx.media3.exoplayer.source.chunk.MediaChunkIterator
import androidx.media3.exoplayer.trackselection.AdaptiveTrackSelection
import androidx.media3.exoplayer.upstream.BandwidthMeter
import com.google.common.collect.ImmutableList

/**
 * Follows the connection, within a [QualityLimit] that can change at any time. ExoPlayer's own limits would
 * throw away what has been loaded and stop the picture, for example each time the player gets small.
 *
 * Runs on the playback thread.
 */
@OptIn(UnstableApi::class)
private class LimitedTrackSelection(
    group: TrackGroup,
    tracks: IntArray,
    type: Int,
    bandwidthMeter: BandwidthMeter,
    checkpoints: List<AdaptationCheckpoint>,
    private val limit: () -> QualityLimit,
) : AdaptiveTrackSelection(
    group,
    tracks,
    type,
    bandwidthMeter,
    DEFAULT_MIN_DURATION_FOR_QUALITY_INCREASE_MS.toLong(),
    DEFAULT_MAX_DURATION_FOR_QUALITY_DECREASE_MS.toLong(),
    DEFAULT_MIN_DURATION_TO_RETAIN_AFTER_DISCARD_MS.toLong(),
    DEFAULT_MAX_WIDTH_TO_DISCARD,
    DEFAULT_MAX_HEIGHT_TO_DISCARD,
    DEFAULT_BANDWIDTH_FRACTION,
    DEFAULT_BUFFERED_FRACTION_TO_LIVE_EDGE_FOR_QUALITY_INCREASE,
    checkpoints,
    Clock.DEFAULT,
) {
    private val lines = List(length) { getFormat(it).lines }
    private var applied = limit()
    private var selected = super.getSelectedIndex()
    /** More is allowed since the last choice. */
    private var raised = false
    private var bandwidth = 0L

    /** The best one that the connection carries. */
    private val affordable get() = (0 until length).firstOrNull { getFormat(it).bitrate <= bandwidth } ?: (length - 1)

    /** Only used to learn the [effectiveBitrate], which the base class works out from a lot of things. */
    override fun canSelectFormat(format: Format, trackBitrate: Int, effectiveBitrate: Long): Boolean {
        bandwidth = effectiveBitrate
        return super.canSelectFormat(format, trackBitrate, effectiveBitrate)
    }

    override fun updateSelectedTrack(
        playbackPositionUs: Long,
        bufferedDurationUs: Long,
        availableDurationUs: Long,
        queue: List<MediaChunk>,
        mediaChunkIterators: Array<out MediaChunkIterator>,
    ) {
        super.updateSelectedTrack(playbackPositionUs, bufferedDurationUs, availableDurationUs, queue, mediaChunkIterators)
        val usual = super.getSelectedIndex()
        // Otherwise a better size has to wait until a lot has been loaded.
        val picked = pick(limit(), if (raised) minOf(affordable, usual) else usual)
        raised = false
        // A track that cannot be loaded is left out for a while, whatever the limit says.
        selected = if (isTrackExcluded(picked, SystemClock.elapsedRealtime())) usual else picked
    }

    override fun getSelectedIndex() = selected

    private fun pick(limit: QualityLimit, wanted: Int): Int =
        (0 until length).firstOrNull { getFormat(it) == limit.fixed } ?: limit.pick(wanted, lines)

    /**
     * What has been loaded in advance makes room for something better: soon when more is allowed than before, and
     * later in the queue when the connection has become faster.
     */
    override fun evaluateQueueSize(playbackPositionUs: Long, queue: List<MediaChunk>): Int {
        val before = applied
        applied = limit()
        raised = raised || applied.fixed != before.fixed ||
            applied.maxLines > before.maxLines || applied.minLines > before.minLines
        val replaceFrom = if (raised) {
            val best = pick(applied, affordable)
            queue.indexOfFirst { it.startTimeUs >= playbackPositionUs + KEEP_US && it.trackFormat.isWorseThan(best) }
        } else {
            val worthwhile = minOf(lines[selected], HD_LINES)
            queue.indexOfFirst { it.startTimeUs >= playbackPositionUs + KEEP_LONG_US && it.trackFormat.lines < worthwhile }
        }
        return if (replaceFrom < 0) queue.size else replaceFrom
    }

    /** Somebody who chose a size wants to see that one, even if it is smaller. */
    private fun Format.isWorseThan(track: Int) =
        if (getFormat(track) == applied.fixed) this != applied.fixed else lines < this@LimitedTrackSelection.lines[track]

    private val Format.lines get() = qualityLines(width, height)

    private companion object {
        /** Enough to load the new quality without a stop. */
        const val KEEP_US = 3_000_000L
        /** Nothing is loaded twice for a small gain in a few seconds. */
        const val KEEP_LONG_US = 25_000_000L
        const val HD_LINES = 720
    }
}

@OptIn(UnstableApi::class)
internal class LimitedTrackSelectionFactory(private val limit: () -> QualityLimit) : AdaptiveTrackSelection.Factory() {
    override fun createAdaptiveTrackSelection(
        group: TrackGroup,
        tracks: IntArray,
        type: Int,
        bandwidthMeter: BandwidthMeter,
        adaptationCheckpoints: ImmutableList<AdaptiveTrackSelection.AdaptationCheckpoint>,
    ): AdaptiveTrackSelection =
        if (group.type == C.TRACK_TYPE_VIDEO) {
            LimitedTrackSelection(group, tracks, type, bandwidthMeter, adaptationCheckpoints, limit)
        } else {
            super.createAdaptiveTrackSelection(group, tracks, type, bandwidthMeter, adaptationCheckpoints)
        }
}
