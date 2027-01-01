package io.github.heartsantor.mytube.data.feed

import io.github.heartsantor.mytube.data.remote.ResultPage
import io.github.heartsantor.mytube.data.remote.Topic
import io.github.heartsantor.mytube.model.Video
import java.io.IOException
import java.util.Collections
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class FeedBuilderTest {
    private val asked: MutableList<Topic> = Collections.synchronizedList(mutableListOf())
    private var online = true

    private fun videos(prefix: String, count: Int) = List(count) { Video("$prefix$it", "", channelId = "$prefix$it") }

    /** Three pages for every topic. */
    private fun page(topic: Topic, number: Int): ResultPage<Video> {
        asked += topic
        if (!online) throw IOException()
        return ResultPage(videos("$topic-$number-", 20), if (number == 3) null else ({ page(topic, number + 1) }))
    }

    private fun builder(
        vararg sources: FeedSource,
        liked: List<Topic> = emptyList(),
        allowed: (Video) -> Boolean = { true },
        shownBefore: Set<String> = emptySet(),
        continued: List<Video> = emptyList(),
    ) = FeedBuilder(sources.toList(), liked, { page(it, 1) }, allowed, shownBefore, continued)

    private suspend fun FeedBuilder.all(): List<Video> = generateSequence { Unit }.fold(emptyList()) { list, _ ->
        list + more().ifEmpty { return list }
    }

    @Test
    fun `what is on the device needs no request`() = runTest {
        assertEquals(5, builder(FeedSource(1, videos("a", 5))).fromDevice().size)
        assertEquals(emptyList<Topic>(), asked)
    }

    @Test
    fun `starts with three requests, where music needs two`() = runTest {
        builder().more()
        assertEquals(setOf(Topic.MUSIC, Topic.GAMING), asked.toSet())
        asked.clear()
        builder(liked = listOf(Topic.NEWS, Topic.SPORTS)).more()
        assertEquals(setOf(Topic.NEWS, Topic.SPORTS), asked.toSet())
    }

    @Test
    fun `later asks for one topic at a time and only when videos are running out`() = runTest {
        val builder = builder()
        builder.more()
        val before = asked.size
        builder.more()
        assertEquals(before, asked.size)
        builder.more()
        assertEquals(before + 1, asked.size)
    }

    @Test
    fun `goes through all pages of all topics without showing anything twice`() = runTest {
        val all = builder(FeedSource(4, videos("a", 30))).all()
        assertEquals(30 + 6 * 3 * 20, all.size)
        assertEquals(all.size, all.distinctBy(Video::id).size)
        assertEquals(6 * 3, asked.size)
    }

    @Test
    fun `leaves out what is not wanted and what is in the list already`() = runTest {
        val own = videos("a", 10)
        val all = builder(FeedSource(1, own), allowed = { it.id != "a5" }, continued = own.take(3)).all()
        assertEquals(setOf("a3", "a4", "a6", "a7", "a8", "a9"), all.map(Video::id).filter { it.startsWith("a") }.toSet())
    }

    @Test
    fun `goes on when a topic begins with videos that are in the list already`() = runTest {
        val known = videos("MUSIC-1-", 15) + videos("GAMING-1-", 15)
        assertEquals(6 * 3 * 20 - 30, builder(continued = known).all().size)
    }

    @Test
    fun `asks for more before it shows one channel again and again`() = runTest {
        val builder = FeedBuilder(emptyList(), emptyList(), { topic ->
            if (topic == Topic.MUSIC) ResultPage(videos("one", 20).map { it.copy(channelId = "one") }, null) else page(topic, 1)
        }, { true })
        val places = List(4) { builder.more() }.flatten().withIndex().filter { it.value.channelId == "one" }.map { it.index }
        places.zipWithNext { a, b -> assertTrue("$a and $b", b - a > CHANNEL_GAP) }
    }

    @Test
    fun `what was shown before comes after the rest`() = runTest {
        val first = builder(FeedSource(1, videos("a", 10)), shownBefore = setOf("a0", "a1")).fromDevice()
        assertEquals(listOf("a2", "a3"), first.take(2).map(Video::id))
        assertEquals(listOf("a0", "a1"), first.takeLast(2).map(Video::id))
    }

    @Test
    fun `without a connection it still offers what is on the device, then it fails and can go on later`() = runTest {
        online = false
        val builder = builder(FeedSource(1, videos("a", 25)))
        assertEquals(20, builder.more().size)
        assertEquals(5, builder.more().size)
        try {
            builder.more()
            fail("There is nothing left")
        } catch (_: IOException) {
        }
        online = true
        assertTrue(builder.more().isNotEmpty())
    }

    @Test
    fun `one failing topic does not matter`() = runTest {
        val builder = FeedBuilder(emptyList(), emptyList(), { if (it == Topic.GAMING) throw IOException() else page(it, 1) }, { true })
        assertEquals(20, builder.more().size)
    }

    @Test
    fun `a single channel does not end the list`() = runTest {
        val builder = FeedBuilder(listOf(FeedSource(1, List(5) { Video("v$it", "", channelId = "one") })), emptyList(), { ResultPage(emptyList(), null) }, { true })
        assertEquals(5, builder.all().size)
    }
}
