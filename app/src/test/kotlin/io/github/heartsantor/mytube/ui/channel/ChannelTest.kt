package io.github.heartsantor.mytube.ui.channel

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.text.LinkAnnotation
import io.github.heartsantor.mytube.data.remote.ChannelTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChannelTest {
    @Test
    fun `only the tabs a channel has are shown`() {
        val lists = listOf(ChannelTab.VIDEOS, ChannelTab.SHORTS, ChannelTab.PLAYLISTS)
        assertEquals(
            listOf(PageTab.HOME, PageTab.VIDEOS, PageTab.SHORTS, PageTab.PLAYLISTS, PageTab.POSTS),
            pageTabs(lists, hasHome = true, hasPosts = true, hideShorts = false),
        )
        assertEquals(listOf(PageTab.VIDEOS, PageTab.PLAYLISTS), pageTabs(lists, hasHome = false, hasPosts = false, hideShorts = true))
        assertEquals(emptyList<PageTab>(), pageTabs(emptyList(), hasHome = false, hasPosts = false, hideShorts = false))
    }

    private fun links(text: String) = withLinks(text).let { linked ->
        linked.getLinkAnnotations(0, linked.length).map { (it.item as LinkAnnotation.Url).url to text.substring(it.start, it.end) }
    }

    @Test
    fun `a link leads to its tab`() {
        assertEquals(PageTab.HOME, pageTab("featured"))
        assertEquals(PageTab.LIVE, pageTab("streams"))
        assertEquals(PageTab.POSTS, pageTab("community"))
        assertNull(pageTab("about"))
        assertNull(pageTab(null))
    }

    @Test
    fun `addresses in a description become links without what surrounds them`() {
        fun link(url: String) = url to url
        assertEquals(
            listOf(link("https://example.com/a?b=c"), link("http://example.org")),
            links("Shop: https://example.com/a?b=c.\nMore (see http://example.org)!"),
        )
        assertEquals(listOf(link("https://en.wikipedia.org/wiki/Tube_(band)")), links("https://en.wikipedia.org/wiki/Tube_(band)"))
        assertEquals(emptyList<Pair<String, String>>(), links("No links here: http://"))
    }

    @Test
    fun `addresses are shown without what nobody reads`() {
        assertEquals("instagram.com/name", shortAddress("https://www.instagram.com/name/"))
        assertEquals("example.com", shortAddress("http://example.com"))
    }

    @Test
    fun `a speed chosen in the player is one of the choices`() {
        assertEquals(listOf(null, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f), speedChoices(null))
        assertEquals(speedChoices(null), speedChoices(1.5f))
        assertEquals(listOf(1f, 1.1f, 1.25f), speedChoices(1.1f).filterNotNull().filter { it in 1f..1.25f })
    }

    @Test
    fun `the header leaves before the list moves and comes back after it`() {
        val scroll = HeaderScroll().apply { height = 100 }
        val finger = NestedScrollSource.UserInput

        assertEquals(Offset(0f, -60f), scroll.onPreScroll(Offset(5f, -60f), finger))
        assertEquals(Offset(0f, -40f), scroll.onPreScroll(Offset(0f, -60f), finger))
        assertEquals(-100f, scroll.offset)

        // On the way back the list comes first, and the header takes what it leaves over.
        assertEquals(Offset.Zero, scroll.onPreScroll(Offset(0f, 30f), finger))
        assertEquals(Offset(0f, 30f), scroll.onPostScroll(Offset.Zero, Offset(0f, 30f), finger))
        assertEquals(Offset(0f, 70f), scroll.onPostScroll(Offset.Zero, Offset(0f, 90f), finger))
        assertEquals(0f, scroll.offset)
    }

    @Test
    fun `a header that gets lower does not push the list`() {
        val scroll = HeaderScroll().apply { height = 300 }
        val finger = NestedScrollSource.UserInput
        scroll.onPreScroll(Offset(0f, -300f), finger)

        scroll.height = 200
        assertEquals(-200f, scroll.offset)
        assertEquals(Offset(0f, 0f), scroll.onPreScroll(Offset(0f, -50f), finger))

        // It stays out of sight when it gets higher again, and where it was when it is half visible.
        scroll.height = 300
        assertEquals(-300f, scroll.offset)
        scroll.onPostScroll(Offset.Zero, Offset(0f, 250f), finger)
        scroll.height = 200
        assertEquals(-50f, scroll.offset)
    }

    @Test
    fun `a stored position of the header waits until its height is known`() {
        assertEquals(-120f, HeaderScroll(-120f).apply { height = 300 }.offset)
        assertEquals(-100f, HeaderScroll(-120f).apply { height = 100 }.offset)
    }
}
