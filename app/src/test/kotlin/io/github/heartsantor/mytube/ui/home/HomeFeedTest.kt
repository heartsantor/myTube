package io.github.heartsantor.mytube.ui.home

import io.github.heartsantor.mytube.data.feed.FeedBuilder
import io.github.heartsantor.mytube.data.feed.FeedSource
import io.github.heartsantor.mytube.data.feed.StoredFeed
import io.github.heartsantor.mytube.data.remote.ResultPage
import io.github.heartsantor.mytube.data.remote.Topic
import io.github.heartsantor.mytube.model.Video
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeFeedTest {
    private var now = TimeUnit.DAYS.toMillis(1000)
    private var online = true
    private var country = "BD"
    private var stored: StoredFeed? = null
    private var own = emptyList<Video>()
    private var requests = 0
    private var builds = 0

    private fun videos(prefix: String, count: Int) = List(count) { Video("$prefix$it", "", channelId = "$prefix$it") }

    private fun storedFeed(minutesAgo: Long, videos: List<Video> = videos("old", 12)) =
        StoredFeed(now - TimeUnit.MINUTES.toMillis(minutesAgo), "BD", listOf(Topic.NEWS), videos)

    private fun CoroutineScope.feed() = HomeFeed(
        scope = this,
        last = { stored },
        keep = { stored = it },
        country = { country },
        build = { shownBefore, continued ->
            val build = ++builds
            FeedBuilder(
                listOf(FeedSource(4, own)), listOf(Topic.GAMING),
                firstPage = { topic ->
                    synchronized(this@HomeFeedTest) { requests++ }
                    if (!online) throw IOException()
                    ResultPage(videos("$topic$build-", 20), null)
                },
                allowed = { true },
                shownBefore = shownBefore.mapTo(HashSet(), Video::id),
                continued = continued,
            )
        },
        findShorts = { videos("short", 3) },
        now = { now },
    )

    private suspend fun HomeFeed.awaitThat(wanted: (HomeFeedState) -> Boolean) = withTimeout(5_000) { state.first(wanted) }
    private val HomeFeedState.ids get() = videos.map(Video::id)
    private fun test(block: suspend CoroutineScope.() -> Unit) = runBlocking { block() }

    @Test
    fun `a recent list is shown again without asking anybody`() = test {
        stored = storedFeed(minutesAgo = 10)
        val feed = feed()
        val state = feed.awaitThat { it.ready }
        assertEquals(stored?.videos, state.videos)
        assertFalse(state.loading)
        feed.refreshIfOld()
        assertEquals(0, builds)
    }

    @Test
    fun `an old list stays where it is, and the newer one waits`() = test {
        stored = storedFeed(minutesAgo = 31)
        val old = stored?.videos
        val feed = feed()
        val waiting = feed.awaitThat { it.hasNewer }
        assertEquals(old, waiting.videos)
        feed.showNewer()
        val shown = feed.state.value
        assertFalse(shown.hasNewer)
        assertEquals(now, shown.builtAt)
        assertTrue(shown.ids.none { it.startsWith("old") })
        assertTrue(requests <= 3)
    }

    @Test
    fun `the first list begins with what is on the device`() = test {
        own = videos("own", 5)
        val state = feed().awaitThat { it.videos.isNotEmpty() }
        assertEquals(own, state.videos)
        assertEquals(0, requests)
    }

    @Test
    fun `without anything on the device the topics are asked`() = test {
        val state = feed().awaitThat { it.videos.isNotEmpty() }
        assertEquals(20, state.videos.size)
        assertTrue(requests in 1..3)
    }

    @Test
    fun `without a connection the old list stays`() = test {
        online = false
        stored = storedFeed(minutesAgo = 300)
        val feed = feed()
        val failed = feed.awaitThat { it.refreshError != null }
        assertEquals(stored?.videos, failed.videos)
        // Coming back right away does not ask again, pulling does.
        feed.refreshIfOld()
        assertEquals(1, builds)
        online = true
        feed.refresh()
        assertTrue(feed.state.value.refreshing)
        val shown = feed.awaitThat { !it.refreshing }
        assertNull(shown.refreshError)
        assertTrue(shown.ids.none { it.startsWith("old") })
    }

    @Test
    fun `no list and no connection is a failure that can be tried again`() = test {
        online = false
        val feed = feed()
        val failed = feed.awaitThat { it.refreshError != null }
        assertTrue(failed.videos.isEmpty())
        assertFalse(failed.loading)
        online = true
        feed.refresh()
        feed.awaitThat { it.videos.isNotEmpty() && it.refreshError == null }
    }

    @Test
    fun `goes on where a stored list ends`() = test {
        stored = storedFeed(minutesAgo = 1)
        val feed = feed()
        feed.awaitThat { it.ready }
        feed.loadMore()
        val longer = feed.awaitThat { it.videos.size > 12 && !it.loading }
        assertEquals(List(12) { "old$it" }, longer.ids.take(12))
        assertEquals(longer.ids, longer.ids.distinct())
    }

    @Test
    fun `at the end of the list the newer one follows`() = test {
        own = videos("old", 3)
        stored = storedFeed(minutesAgo = 31)
        val feed = feed()
        feed.awaitThat { it.hasNewer }
        val before = requests
        feed.loadMore()
        val longer = feed.awaitThat { it.videos.size > 12 && !it.loading }
        assertFalse(longer.hasNewer)
        assertEquals(before, requests)
        assertEquals(longer.ids, longer.ids.distinct())
    }

    @Test
    fun `somebody at the end of an old list waits for the newer one, and nobody is asked twice`() = test {
        stored = storedFeed(minutesAgo = 31)
        val feed = feed()
        feed.awaitThat { it.ready }
        feed.loadMore()
        val longer = feed.awaitThat { it.videos.size > 12 && !it.loading }
        assertEquals(List(12) { "old$it" }, longer.ids.take(12))
        assertEquals(1, builds)
        assertTrue("$requests", requests <= 3)
    }

    @Test
    fun `a stored list of which everything has been watched is no list`() = test {
        stored = storedFeed(minutesAgo = 1, videos = emptyList())
        assertEquals(20, feed().awaitThat { it.videos.isNotEmpty() }.videos.size)
    }

    @Test
    fun `a failure further down stops there and can be tried again`() = test {
        stored = storedFeed(minutesAgo = 1)
        online = false
        val feed = feed()
        feed.awaitThat { it.ready }
        feed.loadMore()
        assertEquals(12, feed.awaitThat { it.moreError != null }.videos.size)
        online = true
        feed.loadMore()
        feed.awaitThat { it.videos.size > 12 && it.moreError == null }
    }

    @Test
    fun `comes to an end`() = test {
        val feed = feed()
        feed.awaitThat { it.videos.isNotEmpty() }
        while (!feed.state.value.atEnd) {
            feed.loadMore()
            feed.awaitThat { !it.loading }
        }
        assertEquals(6 * 20, feed.state.value.videos.size)
    }

    @Test
    fun `another country gets a new list at once`() = test {
        stored = storedFeed(minutesAgo = 1)
        val feed = feed()
        feed.awaitThat { it.ready }
        country = "DE"
        feed.refreshIfOld()
        val shown = feed.awaitThat { it.ids.none { id -> id.startsWith("old") } }
        assertTrue(shown.videos.isNotEmpty())
        feed.refreshIfOld()
        assertEquals(1, builds)
    }

    @Test
    fun `nothing stays of a list that has to be forgotten, also without a connection`() = test {
        stored = storedFeed(minutesAgo = 1)
        online = false
        val feed = feed()
        feed.awaitThat { it.ready }
        feed.loadMore()
        feed.forget()
        assertTrue(feed.awaitThat { it.refreshError != null }.videos.isEmpty())
        assertEquals(emptyList<Video>(), stored?.videos)
        online = true
        feed.refresh()
        assertTrue(feed.awaitThat { it.videos.isNotEmpty() }.ids.none { it.startsWith("old") })
    }

    @Test
    fun `Shorts are found once and stored with the list`() = test {
        stored = storedFeed(minutesAgo = 1)
        val feed = feed()
        feed.awaitThat { it.ready }
        feed.loadShorts()
        assertEquals(3, feed.awaitThat { it.shorts != null }.shorts?.size)
        withTimeout(5_000) { while (stored?.shorts == null) yield() }
    }

    @Test
    fun `Shorts that are on their way also arrive in a list that was made meanwhile`() = test {
        stored = storedFeed(minutesAgo = 31)
        val feed = feed()
        feed.awaitThat { it.hasNewer }
        feed.loadShorts()
        feed.showNewer()
        assertEquals(null, feed.state.value.shorts)
        feed.awaitThat { it.shorts != null }
    }
}
