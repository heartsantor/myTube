package io.github.heartsantor.mytube.ui.search

import io.github.heartsantor.mytube.data.ContentFilter
import io.github.heartsantor.mytube.data.remote.SearchDate
import io.github.heartsantor.mytube.data.remote.SearchDuration
import io.github.heartsantor.mytube.data.remote.SearchFeature
import io.github.heartsantor.mytube.data.remote.SearchOptions
import io.github.heartsantor.mytube.data.remote.SearchOrder
import io.github.heartsantor.mytube.data.remote.SearchResult
import io.github.heartsantor.mytube.data.remote.SearchType
import io.github.heartsantor.mytube.data.settings.ShortsPlace
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.MediaItemRef
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.VideoProgress
import java.io.IOException
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTest {
    private val filters = SearchFilters(SearchDate.THIS_WEEK, SearchDuration.LONG, setOf(SearchFeature.HD), SearchOrder.POPULARITY)

    private fun video(id: String, short: Boolean = false) = Video(id, "Title $id", isShort = short)

    @Test
    fun `pills and filters become one set of options`() {
        assertEquals(SearchOptions(), SearchRequest("cats").options)
        assertEquals(
            SearchOptions(
                SearchType.VIDEOS, SearchDate.THIS_WEEK, SearchDuration.LONG,
                setOf(SearchFeature.HD, SearchFeature.LIVE), SearchOrder.POPULARITY, exact = true,
            ),
            SearchRequest("cats", SearchKind.LIVE, filters, exact = true).options,
        )
    }

    @Test
    fun `channels and playlists are only sorted`() {
        val request = SearchRequest("cats", SearchKind.CHANNELS, filters)
        assertEquals(SearchOptions(SearchType.CHANNELS, order = SearchOrder.POPULARITY), request.options)
        assertEquals(1, request.filterCount)
        assertEquals(4, request.copy(kind = SearchKind.VIDEOS).filterCount)
        assertEquals(0, SearchRequest("cats", SearchKind.LIVE).filterCount)
    }

    @Test
    fun `recent means this week, or less when that was chosen`() {
        fun date(chosen: SearchDate?) = SearchRequest("cats", SearchKind.RECENT, SearchFilters(chosen)).options.date
        assertEquals(SearchDate.THIS_WEEK, date(null))
        assertEquals(SearchDate.THIS_WEEK, date(SearchDate.THIS_YEAR))
        assertEquals(SearchDate.TODAY, date(SearchDate.TODAY))
    }

    @Test
    fun `unwatched videos are looked for among all videos`() {
        assertEquals(SearchKind.VIDEOS, SearchKind.UNWATCHED.asked)
        assertEquals(SearchRequest("cats", SearchKind.VIDEOS).options, SearchRequest("cats", SearchKind.UNWATCHED).options)
        val rows = listOf("new", "begun", "seen").map { SearchRow.Item(video(it)) } + SearchRow.TopChannel(Channel("UC", "Cats"))
        val progress = mapOf("begun" to VideoProgress(50, 100), "seen" to VideoProgress(99, 100))
        assertEquals(listOf("v:new", "v:begun"), rows.unwatched(progress).map { it.key })
    }

    @Test
    fun `watched videos are found by all of the words`() {
        val videos = listOf(Video("a", "Funny cats", channelName = "Zoo"), Video("b", "Cats"), Video("c", "Dogs", channelName = "Cats zoo"))
        assertEquals(listOf("a", "c"), videos.withWords("zoo  CATS").map { it.id })
        assertEquals(3, videos.withWords("").size)
    }

    @Test
    fun `a search survives being stored`() {
        val request = SearchRequest("cats", SearchKind.VIDEOS, filters, exact = true)
        assertEquals(request, Json.decodeFromString<SearchRequest>(Json.encodeToString(request)))
    }

    @Test
    fun `own searches come first and only once`() {
        assertEquals(
            listOf(Suggestion("Cats", true), Suggestion("cats and dogs", false), Suggestion("catsuit", false)),
            suggestions(listOf("Cats"), listOf("cats", "cats and dogs", "catsuit", "Cats and dogs")),
        )
    }

    @Test
    fun `finds the typed part of a suggestion`() {
        assertEquals(3, typedLength("Cats", "cat"))
        assertEquals(3, typedLength("cats", " cat "))
        assertEquals(0, typedLength("funny cats", "cat"))
        assertEquals(0, typedLength("cats", ""))
    }

    @Test
    fun `tells a pasted link from a typed one`() {
        val link = "https://youtu.be/dQw4w9WgXcQ"
        assertTrue(isPastedLink("", link))
        assertTrue(isPastedLink("", "Look at this: $link"))
        assertFalse(isPastedLink(link.dropLast(1), link))
        assertFalse(isPastedLink("", "never gonna give you up"))
        assertFalse(isPastedLink("$link ", link))
    }

    @Test
    fun `the channel searched for moves to the top`() {
        val channel = Channel("UC1", "Veri-tasium")
        val items = listOf(video("a"), video("b"), channel, video("c"))
        assertEquals(
            listOf(SearchRow.TopChannel(channel), SearchRow.Item(items[0]), SearchRow.Item(items[1]), SearchRow.Item(items[3])),
            searchRows(SearchRequest("Veritasium "), items, emptyList(), isFirst = true),
        )
        // What is beside the results can also belong to somebody else.
        val videos = listOf(video("x").copy(channelId = "UC1"), video("y").copy(channelId = "UC2"))
        assertEquals(
            SearchRow.TopChannel(channel, videos.take(1)),
            searchRows(SearchRequest("Veritasium"), items, emptyList(), isFirst = true, ofChannel = videos).first(),
        )
        // Another channel, a later page and the list of channels stay as they are.
        val asItems = items.map(SearchRow::Item)
        assertEquals(asItems, searchRows(SearchRequest("science"), items, emptyList(), isFirst = true))
        assertEquals(asItems, searchRows(SearchRequest("Veritasium"), items, emptyList(), isFirst = false))
        assertEquals(asItems, searchRows(SearchRequest("Veritasium", SearchKind.CHANNELS), items, emptyList(), isFirst = true))
    }

    @Test
    fun `Shorts get a line of their own`() {
        val items = listOf("a", "b", "c", "d").map { video(it) }
        val shorts = listOf("s", "t", "u").map { video(it, short = true) }
        fun place(items: List<MediaItemRef>, shorts: List<Video>) =
            searchRows(SearchRequest("cats"), items, shorts, isFirst = true).indexOfFirst { it is SearchRow.Shorts }
        assertEquals(3, place(items, shorts))
        assertEquals(1, place(items.take(1), shorts))
        assertEquals(0, place(emptyList(), shorts))
        assertEquals(-1, place(items, shorts.take(2)))
    }

    @Test
    fun `hidden things are left out`() {
        val rows = listOf(
            SearchRow.TopChannel(Channel("UC1", "One")),
            SearchRow.Item(video("a")),
            SearchRow.Shorts(listOf(video("s", short = true))),
        )
        assertEquals(rows, rows.allowedBy(ContentFilter()))
        assertEquals(rows.drop(1), rows.allowedBy(ContentFilter(hiddenChannels = setOf("UC1"))))
        assertEquals(rows.take(2), rows.allowedBy(ContentFilter(hideShortsIn = setOf(ShortsPlace.SEARCH))))
    }

    @Test
    fun `two lines of Shorts stay apart when what made them different is hidden`() {
        val rows = listOf(
            SearchRow.Shorts(listOf(video("a"), video("shared"))),
            SearchRow.Shorts(listOf(video("b"), video("shared"))),
        )
        val shown = rows.allowedBy(ContentFilter(hiddenVideos = setOf("a", "b")))
        assertEquals(listOf("shared", "shared"), shown.flatMap { (it as SearchRow.Shorts).videos }.map(Video::id))
        assertEquals(rows.map(SearchRow::key), shown.map(SearchRow::key))
    }

    @Test
    fun `pages follow each other without repeating anything`() = runTest(UnconfinedTestDispatcher()) {
        val last = SearchResult(listOf(video("b"), video("c")), emptyList(), null, null, next = null)
        val results = SearchResults(SearchRequest("cats"), backgroundScope) {
            SearchResult(listOf(video("a"), video("b")), emptyList(), null, corrected = "cat", next = { last })
        }
        assertEquals(Spelling(corrected = "cat"), results.spelling.value)
        results.rows.loadMore()
        assertEquals(listOf("v:a", "v:b", "v:c"), results.rows.state.value.items.map(SearchRow::key))
        assertFalse(results.rows.state.value.hasMore)
        assertEquals("cat", results.spelling.value.corrected)
    }

    @Test
    fun `a failed search can be tried again`() = runTest(UnconfinedTestDispatcher()) {
        var offline = true
        val results = SearchResults(SearchRequest("cats"), backgroundScope) {
            if (offline) throw IOException("offline")
            SearchResult(listOf(video("a")), emptyList(), null, null, null)
        }
        assertTrue(results.rows.state.value.error is IOException)
        offline = false
        results.rows.loadMore()
        assertNull(results.rows.state.value.error)
        assertEquals(1, results.rows.state.value.items.size)
    }
}
