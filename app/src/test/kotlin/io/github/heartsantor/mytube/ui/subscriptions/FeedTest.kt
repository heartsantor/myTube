package io.github.heartsantor.mytube.ui.subscriptions

import io.github.heartsantor.mytube.data.local.SubscriptionEntity
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.VideoProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedTest {
    private val now = System.currentTimeMillis()
    private val hour = 3_600_000L
    private val today = now - 5 * hour

    private fun video(id: String, hoursAgo: Long, channel: String = "a") = Video(id, id, channelId = channel, publishedAt = now - hoursAgo * hour)
    private fun ids(videos: List<Video>) = videos.map { it.id }

    private val fresh = video("fresh", 1)
    private val short = video("short", 2).copy(isShort = true)
    private val live = Video("live", "live", channelId = "a", isLive = true)
    private val tonight = video("tonight", -2)
    private val nextWeek = video("nextWeek", -24 * 7)
    private val old = video("old", 30)
    private val stored = listOf(nextWeek, tonight, live, fresh, short, old)

    private val progress = mapOf(
        "fresh" to VideoProgress(positionMs = 60_000, durationMs = 600_000),
        "old" to VideoProgress(positionMs = 590_000, durationMs = 600_000),
    )

    private fun feed(filter: FeedFilter, hiding: FeedHiding = FeedHiding()) = feedOf(stored, filter, progress, hiding, today)

    @Test
    fun `planned videos and Shorts are kept apart, the next one to start first`() {
        val feed = feed(FeedFilter.ALL)
        assertEquals(listOf("live", "fresh", "old"), ids(feed.videos))
        assertEquals(listOf("short"), ids(feed.shorts))
        assertEquals(listOf("tonight", "nextWeek"), ids(feed.planned))
    }

    @Test
    fun `every filter shows its kind only`() {
        fun all(filter: FeedFilter) = feed(filter).let { ids(it.videos + it.shorts + it.planned) }
        assertEquals(listOf("live", "fresh", "short", "tonight"), all(FeedFilter.TODAY))
        assertEquals(listOf("fresh", "old"), all(FeedFilter.VIDEOS))
        assertEquals(listOf("short"), all(FeedFilter.SHORTS))
        assertEquals(listOf("live", "tonight", "nextWeek"), all(FeedFilter.LIVE))
        assertEquals(listOf("fresh"), all(FeedFilter.CONTINUE))
        assertEquals(listOf("live", "short"), all(FeedFilter.UNWATCHED))
    }

    @Test
    fun `hides only what was watched to the end`() {
        assertEquals(listOf("live", "fresh"), ids(feed(FeedFilter.ALL, FeedHiding(watched = true)).videos))
        assertFalse(feed(FeedFilter.ALL, FeedHiding(watched = true)).allHidden)
    }

    @Test
    fun `hides streams, plans and what was begun, but not where they are asked for`() {
        val hiding = FeedHiding(started = true, live = true, planned = true)
        val all = feed(FeedFilter.ALL, hiding)
        assertEquals(listOf("old"), ids(all.videos))
        assertEquals(emptyList<String>(), ids(all.planned))
        val live = feed(FeedFilter.LIVE, hiding)
        assertEquals(listOf("live"), ids(live.videos))
        assertEquals(listOf("tonight", "nextWeek"), ids(live.planned))
        assertEquals(listOf("fresh"), ids(feed(FeedFilter.CONTINUE, hiding).videos))
    }

    @Test
    fun `knows whether a list is empty because everything is hidden`() {
        assertTrue(feedOf(listOf(old), FeedFilter.ALL, progress, FeedHiding(watched = true), today).allHidden)
        assertFalse(feedOf(emptyList(), FeedFilter.ALL, progress, FeedHiding(watched = true), today).allHidden)
    }

    private fun describe(parts: List<FeedPart>) = parts.map {
        when (it) {
            is FeedPart.Videos -> ids(it.videos).joinToString(" ")
            is FeedPart.Planned -> "planned"
            is FeedPart.Shorts -> "shorts"
            FeedPart.UpToDate -> "line"
        }
    }

    private val six = (1L..6L).map { video("v$it", hoursAgo = it) }

    @Test
    fun `rows come after the first few videos`() {
        val feed = Feed(six, shorts = listOf(short), planned = listOf(tonight))
        assertEquals(listOf("v1 v2", "planned", "v3 v4", "shorts", "v5 v6"), describe(feed.arrange(few = 2, seenUntil = 0)))
        assertEquals(listOf("v1 v2 v3", "shorts", "v4 v5 v6"), describe(feed.copy(planned = emptyList()).arrange(few = 3, seenUntil = 0)))
    }

    @Test
    fun `rows are shown even with few or no videos`() {
        assertEquals(listOf("v1", "planned", "shorts"), describe(Feed(six.take(1), listOf(short), listOf(tonight)).arrange(few = 3, seenUntil = 0)))
        assertEquals(listOf("shorts"), describe(Feed(shorts = listOf(short)).arrange(few = 3, seenUntil = 0)))
    }

    @Test
    fun `the line lies between new and known videos`() {
        val lastVisit = now - 2 * hour - hour / 2
        assertEquals(listOf("v1 v2", "line", "v3 v4 v5 v6"), describe(Feed(six).arrange(few = 3, lastVisit)))
        assertEquals(listOf("v1 v2", "shorts", "line", "v3 v4 v5 v6"), describe(Feed(six, listOf(short)).arrange(few = 2, lastVisit)))
    }

    @Test
    fun `there is no line without anything new or without an earlier visit`() {
        assertEquals(listOf("v1 v2 v3 v4 v5 v6"), describe(Feed(six).arrange(few = 3, seenUntil = now)))
        assertEquals(listOf("v1 v2 v3 v4 v5 v6"), describe(Feed(six).arrange(few = 3, seenUntil = 0)))
    }

    private fun channel(id: String, visitedAt: Long = 0) = SubscriptionEntity(id, id, null, subscribedAt = now - 100 * hour, visitedAt = visitedAt)

    @Test
    fun `a channel has news until it is visited or the video is opened`() {
        val channels = listOf(channel("a"), channel("b", visitedAt = now), channel("c"), channel("d"))
        val videos = listOf(video("1", 5, "a"), video("2", 5, "b"), video("3", 5, "c"), video("4", 200, "d"), video("5", -5, "d"))
        assertEquals(setOf("a"), channelsWithNews(channels, videos, opened = setOf("3")))
    }

    @Test
    fun `counts the watched videos of each channel`() {
        assertEquals(mapOf("a" to 2, "b" to 1), countByChannel(mapOf("1" to "a", "2" to "b", "3" to "a")))
        assertEquals(emptyMap<String, Int>(), countByChannel(emptyMap()))
    }

    @Test
    fun `channels with news come first, then the ones watched most`() {
        val order = stripOrder(
            listOf("quiet", "active", "favorite", "new", "newFavorite").map(::channel),
            withNews = setOf("new", "newFavorite"),
            watched = mapOf("favorite" to 9, "newFavorite" to 3),
            newest = mapOf("active" to now),
        )
        assertEquals(listOf("newFavorite", "new", "favorite", "active", "quiet"), order)
    }
}
