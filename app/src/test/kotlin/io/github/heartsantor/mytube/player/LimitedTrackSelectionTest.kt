package io.github.heartsantor.mytube.player

import android.os.Handler
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Timeline
import androidx.media3.common.TrackGroup
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.PlaceholderDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.source.MediaSource.MediaPeriodId
import androidx.media3.exoplayer.source.chunk.MediaChunk
import androidx.media3.exoplayer.source.chunk.MediaChunkIterator
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.BandwidthMeter
import org.junit.Assert.assertEquals
import org.junit.Test

class LimitedTrackSelectionTest {
    private val sizes = listOf(360, 720, 1080, 2160)
    private val group = TrackGroup(
        *sizes.map {
            Format.Builder().setSampleMimeType(MimeTypes.VIDEO_VP9).setWidth(it * 16 / 9).setHeight(it)
                .setAverageBitrate(it * 1_000).build()
        }.toTypedArray(),
    )

    private var bitrate = Long.MAX_VALUE / 2
    private val connection = object : BandwidthMeter {
        override fun getBitrateEstimate() = bitrate
        override fun getTransferListener(): TransferListener? = null
        override fun addEventListener(handler: Handler, listener: BandwidthMeter.EventListener) = Unit
        override fun removeEventListener(listener: BandwidthMeter.EventListener) = Unit
    }

    private var limit = QualityLimit()
    private val selection: ExoTrackSelection = LimitedTrackSelectionFactory { limit }.createTrackSelections(
        arrayOf(ExoTrackSelection.Definition(group, *sizes.indices.toList().toIntArray())),
        connection,
        MediaPeriodId(Any()),
        Timeline.EMPTY,
    )[0]!!

    private fun chosen(queue: List<MediaChunk> = emptyList()): Int {
        val buffered = queue.lastOrNull()?.endTimeUs ?: (30 * C.MICROS_PER_SECOND)
        selection.updateSelectedTrack(0, buffered, C.TIME_UNSET, queue, emptyArray<MediaChunkIterator>())
        return selection.selectedFormat.height
    }

    private class Chunk(format: Format, second: Int) : MediaChunk(
        PlaceholderDataSource.INSTANCE, emptyDataSpec(), format, C.SELECTION_REASON_ADAPTIVE, null,
        second * C.MICROS_PER_SECOND, (second + 1) * C.MICROS_PER_SECOND, second.toLong(), null,
    ) {
        override fun load() = Unit
        override fun cancelLoad() = Unit
        override fun isLoadCompleted() = true
    }

    /** What has been loaded in advance, in pieces of one second. */
    private fun loaded(height: Int, seconds: Int = 20): List<MediaChunk> {
        val format = (0 until group.length).map(group::getFormat).first { it.height == height }
        return List(seconds) { Chunk(format, it) }
    }

    /** How many seconds of [queue] are kept. */
    private fun kept(queue: List<MediaChunk>) = selection.evaluateQueueSize(0, queue)

    @Test
    fun `follows changes of the limit`() {
        assertEquals(2160, chosen())
        limit = QualityLimit(maxLines = 360)
        assertEquals(360, chosen())
        limit = QualityLimit(maxLines = 1080)
        assertEquals(1080, chosen())
    }

    @Test
    fun `follows the connection within the limit`() {
        bitrate = 400_000
        assertEquals(360, chosen())
        limit = QualityLimit(minLines = 720)
        assertEquals(720, chosen())
    }

    @Test
    fun `a larger player gets the better picture after a few seconds`() {
        limit = QualityLimit(maxLines = 360)
        val queue = loaded(360)
        assertEquals(360, chosen(queue))
        assertEquals(20, kept(queue))
        limit = QualityLimit(maxLines = 1080)
        assertEquals(3, kept(queue))
        // Without waiting for a full buffer, as it would after a change of the connection.
        assertEquals(1080, chosen(queue.take(3)))
    }

    @Test
    fun `a larger player loads nothing again that the connection cannot improve`() {
        bitrate = 400_000
        limit = QualityLimit(maxLines = 360)
        val small = loaded(360)
        assertEquals(360, chosen(small))
        limit = QualityLimit(maxLines = 1080)
        assertEquals(20, kept(small))

        limit = QualityLimit(maxLines = 2160)
        assertEquals(20, kept(loaded(720)))
    }

    @Test
    fun `a size chosen by hand replaces what has been loaded, also by something smaller`() {
        assertEquals(2160, chosen())
        limit = QualityLimit(fixed = group.getFormat(1))
        assertEquals(3, kept(loaded(2160)))
        limit = QualityLimit(fixed = group.getFormat(3))
        assertEquals(3, kept(loaded(720)))
        assertEquals(20, kept(loaded(2160)))
    }

    @Test
    fun `stays with a size chosen by hand`() {
        bitrate = 400_000
        limit = QualityLimit(maxLines = 360, fixed = group.getFormat(3))
        assertEquals(2160, chosen())
    }

    @Test
    fun `a fixed size of another codec changes nothing`() {
        limit = QualityLimit(maxLines = 720, fixed = Format.Builder().setWidth(1920).setHeight(1080).build())
        assertEquals(720, chosen())
    }
}

/** A real one needs an address, and addresses only exist on a device. */
private fun emptyDataSpec(): DataSpec {
    val unsafe = Class.forName("sun.misc.Unsafe")
    val instance = unsafe.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
    return unsafe.getMethod("allocateInstance", Class::class.java).invoke(instance, DataSpec::class.java) as DataSpec
}
