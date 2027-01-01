package io.github.heartsantor.mytube

import io.github.heartsantor.mytube.data.lastUsed
import io.github.heartsantor.mytube.data.local.PlaylistEntity
import io.github.heartsantor.mytube.data.local.PlaylistSort
import io.github.heartsantor.mytube.data.local.PlaylistSummary
import io.github.heartsantor.mytube.data.remote.ResultPage
import io.github.heartsantor.mytube.model.RemotePlaylist
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.VideoProgress
import io.github.heartsantor.mytube.model.isWatched
import io.github.heartsantor.mytube.ui.LocalPlaylistRoute
import io.github.heartsantor.mytube.ui.playlist.PlaylistFilter
import io.github.heartsantor.mytube.ui.playlist.Selection
import io.github.heartsantor.mytube.ui.playlist.VideoFilter
import io.github.heartsantor.mytube.ui.playlist.allVideos
import io.github.heartsantor.mytube.ui.playlist.byTitle
import io.github.heartsantor.mytube.ui.playlist.matches
import io.github.heartsantor.mytube.ui.playlist.moved
import io.github.heartsantor.mytube.ui.playlist.playlistAsText
import io.github.heartsantor.mytube.ui.playlist.playlistEntries
import io.github.heartsantor.mytube.ui.playlist.sortedFor
import io.github.heartsantor.mytube.ui.playlist.temporaryPlaylistUrl
import io.github.heartsantor.mytube.ui.playlist.usefulFilters
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistListsTest {
    private val a = Video("a", "banana", channelName = "Fruit", durationSec = 300, views = 10, publishedAt = 3)
    private val b = Video("b", "Apple", channelName = "Fruit", durationSec = 60, views = 30, publishedAt = 1, isShort = true)
    private val c = Video("c", "cherry", channelName = "Trees", durationSec = 0)
    private val list = listOf(a, b, c)

    private fun sorted(sort: PlaylistSort) =
        list.sortedFor(sort, mapOf("a" to 100L, "b" to 200L, "c" to 200L)).joinToString("") { it.id }

    @Test
    fun `sorts a playlist`() {
        assertEquals("abc", sorted(PlaylistSort.MANUAL))
        assertEquals("added together, so they stay in their order", "bca", sorted(PlaylistSort.ADDED_NEWEST))
        assertEquals("the exact opposite", "acb", sorted(PlaylistSort.ADDED_OLDEST))
        assertEquals("bac", sorted(PlaylistSort.TITLE))
        assertEquals("bac", sorted(PlaylistSort.POPULAR))
    }

    @Test
    fun `puts what is unknown at the end`() {
        assertEquals("abc", sorted(PlaylistSort.PUBLISHED_NEWEST))
        assertEquals("bac", sorted(PlaylistSort.PUBLISHED_OLDEST))
        assertEquals("bac", sorted(PlaylistSort.SHORTEST))
    }

    @Test
    fun `moves a video up and down`() {
        assertEquals(listOf(2, 3, 1, 4), listOf(1, 2, 3, 4).moved(0, 2))
        assertEquals(listOf(4, 1, 2, 3), listOf(1, 2, 3, 4).moved(3, 0))
        assertEquals(listOf(1, 2), listOf(1, 2).moved(1, 1))
    }

    @Test
    fun `finds videos by title and channel`() {
        assertEquals(listOf(b), list.filter { it.matches("aPP") })
        assertEquals(listOf(a, b), list.filter { it.matches("fruit") })
        assertEquals("nothing typed yet", list, list.filter { it.matches("") })
        assertTrue(list.none { it.matches("plum") })
        assertTrue("no wildcards", list.none { it.matches("%") })
    }

    @Test
    fun `a video counts as watched near its end`() {
        assertTrue(VideoProgress(95, 100).isWatched)
        assertFalse("still listed under Continue watching", VideoProgress(94, 100).isWatched)
        assertFalse("the length is not known yet", VideoProgress(95, 0).isWatched)
        assertFalse(null.isWatched)
    }

    @Test
    fun `offers only filters that change something`() {
        val all = listOf(VideoFilter.ALL, VideoFilter.VIDEOS, VideoFilter.SHORTS, VideoFilter.UNWATCHED)
        assertEquals(listOf(VideoFilter.ALL, VideoFilter.VIDEOS, VideoFilter.SHORTS), usefulFilters(list, all))
        assertEquals(all, usefulFilters(list, all, mapOf("a" to VideoProgress(99, 100))))
        assertTrue("nothing to choose from", usefulFilters(listOf(a, c), all).isEmpty())
        assertTrue(usefulFilters(emptyList(), all).isEmpty())
    }

    private fun page(vararg ids: String, next: (suspend () -> ResultPage<Video>)? = null) = ResultPage(ids.map { Video(it, it) }, next)

    @Test
    fun `loads all pages, each video once`() = runTest {
        val progress = mutableListOf<Int>()
        val videos = page("a", "b", next = { page("b", "c", next = { page("d") }) }).allVideos(100, progress::add)
        assertEquals("abcd", videos.joinToString("") { it.id })
        assertEquals(listOf(2, 3, 4), progress)
    }

    @Test
    fun `stops loading at the limit and when nothing new comes`() = runTest {
        var loaded = 0
        fun endless(from: Int): ResultPage<Video> = page("$from", "${from + 1}") { loaded++; endless(from + 2) }
        assertEquals(5, endless(0).allVideos(5).size)
        assertEquals("the third page already has the fifth video", 2, loaded)

        suspend fun repeating(): ResultPage<Video> = page("a", "b") { repeating() }
        assertEquals(2, repeating().allVideos(100).size)
    }

    @Test
    fun `shares a playlist as link and as text`() {
        assertEquals("https://www.youtube.com/watch_videos?video_ids=a,b,c", temporaryPlaylistUrl(list))
        val many = List(60) { Video("v$it", "") }
        assertTrue(temporaryPlaylistUrl(many).endsWith(",v49"))
        assertEquals("Snacks\n\n1. banana\n${a.url}\n\n2. Apple\n${b.url}\n", playlistAsText("Snacks", listOf(a, b)))
    }

    private fun own(id: Long, name: String, count: Int = 1, usedAt: Long = 0) =
        PlaylistSummary(id, name, count, null, createdAt = id, usedAt = usedAt, PlaylistSort.MANUAL)

    @Test
    fun `saves to the list used last, at first to Watch later`() {
        val later = own(PlaylistEntity.WATCH_LATER_ID, "Later")
        assertEquals(later, lastUsed(listOf(own(7, "New"), later)))
        assertEquals("gym", lastUsed(listOf(later.copy(usedAt = 3), own(8, "gym", usedAt = 5), own(9, "New")))?.name)
        assertEquals(null, lastUsed(emptyList()))
    }

    @Test
    fun `lists own and saved playlists`() {
        val entries = playlistEntries(
            listOf(own(PlaylistEntity.WATCH_LATER_ID, "Later"), own(PlaylistEntity.FAVORITES_ID, "Old", 0), own(7, "Work"), own(8, "gym", usedAt = 5), own(9, "New")),
            listOf(RemotePlaylist("PL1", "Zoo", channelName = "Animals", videoCount = 4), RemotePlaylist("RDx", "Mix", videoCount = 25)),
        )
        assertEquals("the one created or used last comes first", listOf("New", "gym", "Work", "Zoo", "Mix"), entries.map { it.title })
        assertEquals(LocalPlaylistRoute(9), entries.first().route)
        assertEquals("a mix has no number", -1L, entries.last().count)
        assertEquals(PlaylistFilter.MIXES, entries.last().kind)
        assertEquals(listOf("gym", "Mix", "New", "Work", "Zoo"), entries.byTitle().map { it.title })
        assertEquals("keys are unique", entries.size, entries.map { it.key }.toSet().size)
    }

    @Test
    fun `ticks videos`() {
        val selection = Selection()
        selection.toggle("a")
        assertFalse("has not been started", selection.active)

        selection.start("a")
        selection.toggle("b")
        assertTrue("a" in selection && "b" in selection)
        selection.toggle("a")
        assertFalse("a" in selection)

        selection.toggleAll(listOf("a", "b"))
        assertTrue("a" in selection && "b" in selection)
        selection.toggleAll(listOf("a", "b"))
        assertTrue("stays open without any ticks", selection.active && "b" !in selection)

        selection.toggle("hidden by a filter")
        selection.toggleAll(listOf("a", "b"))
        selection.toggleAll(listOf("a", "b"))
        assertTrue("hidden by a filter" in selection && "a" !in selection)
        selection.end()
        assertFalse(selection.active)
    }
}
