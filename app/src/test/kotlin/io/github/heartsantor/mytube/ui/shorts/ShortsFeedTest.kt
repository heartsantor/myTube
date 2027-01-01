package io.github.heartsantor.mytube.ui.shorts

import io.github.heartsantor.mytube.data.remote.ResultPage
import io.github.heartsantor.mytube.model.Video
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class ShortsFeedTest {
    /** What has been asked for, in order. */
    private val asked = mutableListOf<String>()
    private var watched = emptySet<String>()
    private var hidden = emptySet<String>()

    private fun page(ids: String, next: String? = null): ResultPage<Video> =
        ResultPage(shorts(ids), next?.let { { asked += "next"; page(it) } })

    private fun feed(related: Map<String, ResultPage<Video>>, popular: ResultPage<Video> = page("")) = ShortsFeed(
        related = { asked += it; related[it] ?: page("") },
        popular = { asked += "popular"; popular },
        watched = { watched },
        allows = { it.id !in hidden },
    )

    private val ShortsFeed.ids get() = list.value.videos.ids()

    @Test
    fun `goes on with relatives of the last one when a list ends`() = runBlocking {
        val feed = feed(mapOf("seed" to page("a b", next = "c d"), "d" to page("d e")))
        feed.startMixed("seed", emptyList())
        repeat(3) { feed.more() }
        assertEquals("a b c d e", feed.ids)
        assertEquals(listOf("seed", "next", "d"), asked)
    }

    @Test
    fun `somebody new gets the popular ones`() = runBlocking {
        val feed = feed(emptyMap(), popular = page("a b"))
        feed.startMixed(null, emptyList())
        feed.more()
        assertEquals("a b", feed.ids)
        assertEquals(listOf("popular"), asked)
    }

    @Test
    fun `new ones of subscribed channels are spread and none is lost`() = runBlocking {
        val feed = feed(mapOf("seed" to page("a b c d", next = "e f g")))
        feed.startMixed("seed", shorts("w x y z"))
        assertEquals("one is there at once", "w", feed.ids)
        feed.more()
        assertEquals("w a b c x d y", feed.ids)
        feed.more()
        assertEquals("w a b c x d y e f g z", feed.ids)
    }

    @Test
    fun `a channel goes on before its relatives come`() = runBlocking {
        val feed = feed(mapOf("d" to page("x")))
        feed.startWith(shorts("b"), channel = { page("a b c", next = "d") })
        feed.more()
        assertEquals("a b c", feed.ids)
        feed.more()
        assertEquals("a b c d", feed.ids)
        feed.more()
        assertEquals("a b c d x", feed.ids)
    }

    @Test
    fun `in a channel watched ones stay where they are`() = runBlocking {
        watched = setOf("a", "c")
        val feed = feed(emptyMap())
        feed.startWith(shorts("b"), channel = { page("a b c") })
        feed.more()
        assertEquals("a b c", feed.ids)
    }

    @Test
    fun `leaves a channel that has been hidden`() = runBlocking {
        val feed = feed(mapOf("c" to page("x")))
        val rest: suspend () -> ResultPage<Video> = { asked += "channel"; page("c", next = "d") }
        feed.startWith(shorts("b"), channel = { ResultPage(shorts("a b"), rest) })
        feed.more()
        hidden = setOf("a", "b", "c", "d")
        feed.more()
        assertEquals("a b c x", feed.ids)
        assertEquals(listOf("channel", "c"), asked)
    }

    @Test
    fun `looks further when a page has nothing to show`() = runBlocking {
        watched = setOf("a", "b")
        hidden = setOf("c")
        val feed = feed(mapOf("seed" to page("a b", next = "c"), "c" to page("d")))
        feed.startMixed("seed", emptyList())
        feed.more()
        assertEquals("c d", feed.ids)
    }

    @Test
    fun `shows watched ones at last and does not ask forever`() = runBlocking {
        watched = setOf("a", "b")
        val feed = feed(mapOf("seed" to page("a b")))
        feed.startMixed("seed", emptyList())
        feed.more()
        assertEquals("a b", feed.ids)
        assertEquals(4, asked.size)
    }
}
