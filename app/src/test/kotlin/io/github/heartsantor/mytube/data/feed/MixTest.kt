package io.github.heartsantor.mytube.data.feed

import io.github.heartsantor.mytube.model.Video
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MixTest {
    private fun video(id: String, channel: String = "channel of $id") = Video(id, id, channelId = channel)
    private fun videos(prefix: String, count: Int) = List(count) { video("$prefix$it") }
    private fun ids(videos: List<Video>) = videos.map(Video::id)

    @Test
    fun `takes more from the sources that matter more, and begins with them`() {
        val sources = listOf(FeedSource(4, videos("new", 20)), FeedSource(3, videos("liked", 20)), FeedSource(1, videos("other", 20)))
        val mixed = ids(mix(sources, 16))
        assertEquals("new0", mixed.first())
        assertEquals(listOf(8, 6, 2), listOf("new", "liked", "other").map { source -> mixed.count { it.startsWith(source) } })
        // Nobody has to wait for long: every source is there in each round of eight.
        mixed.chunked(8).forEach { round -> assertEquals(3, round.map { it.trimEnd { c -> c.isDigit() } }.distinct().size) }
    }

    @Test
    fun `keeps the order within a source`() {
        val mixed = mix(listOf(FeedSource(2, videos("a", 9)), FeedSource(1, videos("b", 9))), 18)
        assertEquals(List(9) { "a$it" }, ids(mixed).filter { it.startsWith("a") })
        assertEquals(List(9) { "b$it" }, ids(mixed).filter { it.startsWith("b") })
    }

    @Test
    fun `shows no video twice, also when several sources or the list before have it`() {
        val same = videos("v", 10)
        val mixed = mix(listOf(FeedSource(1, same), FeedSource(1, same.reversed())), 20, before = same.take(3))
        assertEquals(ids(same).drop(3).toSet(), ids(mixed).toSet())
        assertEquals(7, mixed.size)
    }

    @Test
    fun `puts four other cards between two of one channel`() {
        val busy = List(10) { video("busy$it", "busy") }
        val before = listOf(video("x"), video("last", "busy"))
        val all = before + mix(listOf(FeedSource(9, busy), FeedSource(1, videos("o", 40))), 30, before)
        val places = all.indices.filter { all[it].channelId == "busy" }
        assertTrue(places.size > 4)
        places.zipWithNext { a, b -> assertTrue("$a and $b", b - a > CHANNEL_GAP) }
    }

    @Test
    fun `stops before it breaks the distance, and can be told to ignore it`() {
        val busy = FeedSource(1, List(5) { video("busy$it", "busy") })
        assertEquals(listOf("busy0"), ids(mix(listOf(busy), 5)))
        assertEquals(5, mix(listOf(busy), 5, gap = 0).size)
    }

    @Test
    fun `videos without a known channel do not get in each other's way`() {
        assertEquals(6, mix(listOf(FeedSource(1, List(6) { video("v$it", channel = "") })), 10).size)
    }

    @Test
    fun `nothing to mix gives nothing`() {
        assertEquals(emptyList<Video>(), mix(emptyList(), 10))
        assertEquals(emptyList<Video>(), mix(listOf(FeedSource(3, emptyList())), 10))
    }
}
