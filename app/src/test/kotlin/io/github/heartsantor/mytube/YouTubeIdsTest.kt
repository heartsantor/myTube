package io.github.heartsantor.mytube

import io.github.heartsantor.mytube.model.YouTubeIds
import io.github.heartsantor.mytube.model.YouTubeIds.Link
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeIdsTest {
    private val id = "aqz-KE-bpKQ"

    @Test
    fun `understands every kind of video link`() {
        listOf(
            "https://www.youtube.com/watch?v=$id",
            "https://m.youtube.com/watch?app=desktop&v=$id",
            "https://youtu.be/$id?si=abc",
            "https://www.youtube.com/shorts/$id",
            "https://www.youtube.com/live/$id",
            "https://www.youtube.com/embed/$id",
            "vnd.youtube:$id",
            "youtube.com/watch?v=$id",
            "Look at this: https://youtu.be/$id",
        ).forEach { assertEquals(it, Link.Video(id), YouTubeIds.parse(it)) }
    }

    @Test
    fun `keeps start time and playlist`() {
        assertEquals(Link.Video(id, 90), YouTubeIds.parse("https://youtu.be/$id?t=90"))
        assertEquals(Link.Video(id, 3723), YouTubeIds.parse("https://www.youtube.com/watch?v=$id&t=1h2m3s"))
        assertEquals(Link.Video(id, 0, "PL123"), YouTubeIds.parse("https://www.youtube.com/watch?v=$id&list=PL123"))
    }

    @Test
    fun `understands channels and playlists`() {
        assertEquals(Link.Channel("UCabc"), YouTubeIds.parse("https://www.youtube.com/channel/UCabc/videos"))
        assertEquals(Link.Channel("@blender"), YouTubeIds.parse("https://www.youtube.com/@blender"))
        assertEquals(Link.Playlist("PL123"), YouTubeIds.parse("https://www.youtube.com/playlist?list=PL123"))
    }

    @Test
    fun `ignores everything else`() {
        listOf("big buck bunny", "https://example.com/watch?v=$id", "https://youtube.com.evil.example/watch?v=$id", "https://youtu.be/short", "")
            .forEach { assertNull(it, YouTubeIds.parse(it)) }
    }

    @Test
    fun `channel ids survive the way to a URL and back`() {
        listOf("UCabc", "@blender", "c/Blender").forEach {
            assertEquals(it, YouTubeIds.channelIdFromUrl(YouTubeIds.channelUrl(it)))
        }
        assertEquals("UCabc", YouTubeIds.channelIdFromUrl("https://www.youtube.com/channel/UCabc/videos"))
        assertEquals("@blender", YouTubeIds.channelIdFromUrl("https://www.youtube.com/@blender/videos"))
        assertEquals("", YouTubeIds.channelIdFromUrl(null))
    }
}
