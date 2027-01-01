package io.github.heartsantor.mytube

import io.github.heartsantor.mytube.data.remote.PlayerStreams
import io.github.heartsantor.mytube.player.DashTrack
import io.github.heartsantor.mytube.player.JoinedStreams
import io.github.heartsantor.mytube.player.PlaybackSource
import io.github.heartsantor.mytube.player.StreamSources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JoinedStreamsTest {
    private var now = 1_000_000L
    private val joined = JoinedStreams { now }.apply { note("a", offered = true); note("b", offered = false) }
    private val link = "https://rr5---sn-near.googlevideo.com/videoplayback?expire=2000&itag=251&n=x"

    @Test
    fun `a refused video goes on with the joined stream, and so does the next one`() {
        assertFalse(joined.areBetter)
        assertTrue(joined.onRefused("a", link))
        assertTrue(joined.areBetter)
        assertFalse("there is no third way", joined.onRefused("a", link))
        now += 61 * 60_000
        assertFalse("the visitor number is a new one", joined.areBetter)
    }

    @Test
    fun `an old link or a video without a joined stream needs new links`() {
        assertFalse(joined.onRefused("b", link))
        assertFalse(joined.onRefused("unknown", link))
        assertFalse(joined.onRefused("a", link.replace("2000", "999")))
        assertFalse(joined.onRefused("a", "https://manifest.googlevideo.com/api/manifest/hls_playlist/expire/2000/ei/x"))
        assertFalse(joined.onRefused("a", null))
        assertFalse(joined.areBetter)
    }

    @Test
    fun `separate streams come first as long as they are sent`() {
        val track = DashTrack("251", link, "audio/webm", "opus", 1, 0..1, 2..3)
        val streams = PlayerStreams("a", 60, isLive = false, hlsUrl = "https://hls", listOf(track), listOf(track), emptyList(), 0)
        assertTrue(StreamSources.from(streams) is PlaybackSource.Dash)
        assertEquals(PlaybackSource.Hls("https://hls"), StreamSources.from(streams, joined = true))
        assertTrue(StreamSources.from(streams.copy(hlsUrl = null), joined = true) is PlaybackSource.Dash)
    }
}
