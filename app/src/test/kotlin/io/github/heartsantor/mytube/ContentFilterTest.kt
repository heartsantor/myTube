package io.github.heartsantor.mytube

import io.github.heartsantor.mytube.data.ContentFilter
import io.github.heartsantor.mytube.data.containsWord
import io.github.heartsantor.mytube.data.settings.ShortsPlace
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.RemotePlaylist
import io.github.heartsantor.mytube.model.Video
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentFilterTest {
    private val everywhere = ShortsPlace.entries.toSet()
    private val video = Video("a", "A calm walk", channelId = "UC1", channelName = "Forest")

    @Test
    fun `without rules everything is shown`() {
        assertTrue(ContentFilter().allows(video))
        assertTrue(ContentFilter().allows(video.copy(isShort = true)))
    }

    @Test
    fun `leaves out hidden channels, videos and Shorts`() {
        assertFalse(ContentFilter(hiddenChannels = setOf("UC1")).allows(video))
        assertFalse(ContentFilter(hiddenChannels = setOf("UC1")).allows(Channel("UC1", "Forest")))
        assertFalse(ContentFilter(hiddenVideos = setOf("a")).allows(video))
        assertFalse(ContentFilter(hideShortsIn = everywhere).allows(video.copy(isShort = true)))
        assertTrue(ContentFilter(hideShortsIn = everywhere).allows(video))
    }

    @Test
    fun `leaves out Shorts only in some places`() {
        val filter = ContentFilter(hideShortsIn = setOf(ShortsPlace.HOME, ShortsPlace.SEARCH))
        val short = video.copy(isShort = true)
        assertEquals(listOf(ShortsPlace.SUBSCRIPTIONS, ShortsPlace.CHANNELS), ShortsPlace.entries.filter { filter.allows(short, it) })
        assertTrue("history and playlists", filter.allows(short))
        assertTrue(filter.allows(video, ShortsPlace.HOME))
    }

    @Test
    fun `leaves out videos that are too short or too long`() {
        val filter = ContentFilter(minSec = 60, maxSec = 600)
        fun allows(seconds: Long, change: Video.() -> Video = { this }) = filter.allows(video.copy(durationSec = seconds).change())
        assertEquals(listOf(false, true, true, false), listOf(59L, 60L, 600L, 601L).map { allows(it) })
        assertTrue("the length is not known", allows(0))
        assertTrue(allows(30) { copy(isShort = true) })
        assertTrue(allows(9000) { copy(isLive = true) })
        assertTrue("no upper limit", ContentFilter(minSec = 60).allows(video.copy(durationSec = 90_000)))
    }

    @Test
    fun `leaves out everything with a hidden word`() {
        val filter = ContentFilter(blockedWords = listOf(" WALK ", "", "forest fire"))
        assertFalse(filter.allows(video))
        assertFalse(filter.allows(Channel("UC2", "Walking tours")))
        assertFalse(filter.allows(RemotePlaylist("PL1", "Walks", null, "", 3)))
        assertFalse(filter.allows(RemotePlaylist("PL1", "Summer", null, "Forest walks", 3)))
        assertTrue(filter.allows(RemotePlaylist("PL1", "Summer", null, "Forest", 3)))
        assertTrue(filter.allows(video.copy(title = "A forest")))
        assertFalse(filter.allows(video.copy(title = "The forest fire of 1990")))
    }

    @Test
    fun `a word only counts from its beginning`() {
        assertTrue(containsWord("10 PRANKS that went wrong", "prank"))
        assertTrue(containsWord("(Cat) video", "cat"))
        assertTrue(containsWord("education for your cat", "cat"))
        assertFalse(containsWord("Education", "cat"))
        assertFalse(containsWord("Party", "art"))
        assertTrue(containsWord("Hello #shorts", "#shorts"))
        // The same letter as one sign and as two.
        assertTrue(containsWord("\u09AE\u09DF\u09A8\u09BE", "\u09AE\u09AF\u09BC\u09A8\u09BE"))
    }

    @Test
    fun `works in other scripts`() {
        assertTrue("Chinese has no spaces", containsWord("今天的猫很可爱", "猫"))
        assertTrue(containsWord("বাংলা গান শুনুন", "গান"))
        // The word goes on after a vowel sign, which is no letter for Unicode.
        assertFalse(containsWord("কাগান", "গান"))
    }
}
