package io.github.heartsantor.mytube

import io.github.heartsantor.mytube.model.YouTubeIds
import io.github.heartsantor.mytube.model.YouTubeIds.Link
import io.github.heartsantor.mytube.model.YouTubeIds.Place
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
            "https://www.youtube.com/live/$id",
            "https://www.youtube.com/embed/$id",
            "vnd.youtube:$id",
            "youtube.com/watch?v=$id",
            "Look at this: https://youtu.be/$id",
        ).forEach { assertEquals(it, Link.Video(id), YouTubeIds.parse(it)) }
    }

    @Test
    fun `knows a Short by its link`() {
        assertEquals(Link.Video(id, isShort = true), YouTubeIds.parse("https://www.youtube.com/shorts/$id"))
        assertEquals(Link.Video(id, isShort = true), YouTubeIds.parse("https://youtube.com/shorts/$id?si=abc"))
    }

    @Test
    fun `keeps start time and playlist`() {
        assertEquals(Link.Video(id, 90), YouTubeIds.parse("https://youtu.be/$id?t=90"))
        assertEquals(Link.Video(id, 3723), YouTubeIds.parse("https://www.youtube.com/watch?v=$id&t=1h2m3s"))
        assertEquals(Link.Video(id, 0, "PL123"), YouTubeIds.parse("https://www.youtube.com/watch?v=$id&list=PL123"))
    }

    @Test
    fun `understands channels and playlists`() {
        assertEquals(Link.Channel("UCabc", "videos"), YouTubeIds.parse("https://www.youtube.com/channel/UCabc/videos"))
        assertEquals(Link.Channel("@blender", "playlists"), YouTubeIds.parse("https://m.youtube.com/@blender/playlists?view=1"))
        assertEquals(Link.Channel("c/Blender", "shorts"), YouTubeIds.parse("https://www.youtube.com/c/Blender/shorts"))
        assertEquals(Link.Channel("user/BlenderFoundation"), YouTubeIds.parse("http://youtube.com/user/BlenderFoundation/"))
        assertEquals(Link.Channel("UCabc"), YouTubeIds.parse("https://music.youtube.com/channel/UCabc"))
        assertEquals(Link.Channel("@blender"), YouTubeIds.parse("https://www.youtube.com/@blender"))
        assertEquals(Link.Playlist("PL123"), YouTubeIds.parse("https://www.youtube.com/playlist?list=PL123"))
    }

    @Test
    fun `a video in a list keeps both`() {
        assertEquals(Link.Video(id, 75, "RD$id"), YouTubeIds.parse("https://youtu.be/$id?list=RD$id&index=3&t=1m15s"))
        assertEquals(Link.Video(id, 0, "OLAK5uy_x"), YouTubeIds.parse("https://music.youtube.com/watch?v=$id&list=OLAK5uy_x"))
        // Nobody else can see these.
        assertEquals(Link.Video(id), YouTubeIds.parse("https://www.youtube.com/watch?v=$id&list=WL&index=2"))
    }

    @Test
    fun `understands posts`() {
        assertEquals(Link.Post("UgkxX6"), YouTubeIds.parse("https://www.youtube.com/post/UgkxX6?si=abc"))
        assertEquals(Link.Post("UgkxX6"), YouTubeIds.parse("https://www.youtube.com/channel/UCabc/community?lb=UgkxX6"))
        assertEquals(Link.Channel("@blender", "community"), YouTubeIds.parse("https://www.youtube.com/@blender/community"))
    }

    @Test
    fun `understands searches and hashtags`() {
        assertEquals(Link.Search("two cats"), YouTubeIds.parse("https://m.youtube.com/results?sp=EgI%253D&search_query=two+cats&x=1"))
        assertEquals(Link.Search("two cats"), YouTubeIds.parse("https://music.youtube.com/search?q=two%20cats"))
        assertEquals(Link.Search("#গান"), YouTubeIds.parse("https://www.youtube.com/hashtag/%E0%A6%97%E0%A6%BE%E0%A6%A8?x=1"))
        // A broken address is no reason to crash.
        assertEquals(Link.Search("#100%"), YouTubeIds.parse("https://www.youtube.com/hashtag/100%"))
    }

    @Test
    fun `finds what is on the device`() {
        mapOf(
            "" to Place.HOME, "/" to Place.HOME, "/?gl=BD" to Place.HOME, "/feed/subscriptions" to Place.SUBSCRIPTIONS, "/feed/history?x=1" to Place.HISTORY,
            "/feed/you" to Place.LIBRARY, "/playlist?list=WL" to Place.WATCH_LATER, "/playlist?list=LL" to Place.LIKED,
        ).forEach { (path, place) -> assertEquals(Link.Own(place), YouTubeIds.parse("https://www.youtube.com$path")) }
    }

    @Test
    fun `leaves to YouTube what only YouTube understands`() {
        listOf("clip/UgkxA", "@blender/live", "blender", "feed/trending")
            .forEach { assertEquals(Link.Other("https://www.youtube.com/$it"), YouTubeIds.parse("www.youtube.com/$it")) }
    }

    @Test
    fun `ignores everything else`() {
        listOf(
            "big buck bunny", "https://example.com/watch?v=$id", "https://youtube.com.evil.example/watch?v=$id",
            "https://youtu.be/short", "youtube.com", "",
        ).forEach { assertNull(it, YouTubeIds.parse(it)) }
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
