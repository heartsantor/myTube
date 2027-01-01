package io.github.heartsantor.mytube.data.remote

import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType

class WatchCacheTest {
    private val minute = 60_000L
    private var now = 1_000_000_000L
    private val cache = WatchCache { now }

    private fun page(id: String, minutes: Long, live: Boolean = false) = WatchPage(
        StreamInfo(0, "", "", if (live) StreamType.LIVE_STREAM else StreamType.VIDEO_STREAM, id, id, 0),
        WatchExtras(),
        PlayerStreams(id, 0, live, null, emptyList(), emptyList(), emptyList(), now + minutes * minute),
    )

    @Test
    fun `forgets addresses ten minutes before they expire`() {
        val page = page("a", minutes = 360)
        cache.put("a", page)
        now += 349 * minute
        assertSame(page, cache.page("a"))
        now += minute
        assertNull(cache.page("a"))
    }

    @Test
    fun `keeps live streams for an hour at most`() {
        cache.put("live", page("live", minutes = 360, live = true))
        now += 59 * minute
        assertTrue(cache.page("live") != null)
        now += minute
        assertNull(cache.page("live"))
    }

    @Test
    fun `forgets the video that was not used for longest`() {
        repeat(20) { cache.put("$it", page("$it", minutes = 360)) }
        cache.page("0")
        cache.put("new", page("new", minutes = 360))
        assertTrue(cache.page("0") != null)
        assertNull(cache.page("1"))
    }
}
