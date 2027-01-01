package io.github.heartsantor.mytube.player

import io.github.heartsantor.mytube.model.Video
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

internal fun video(id: String) = Video(id = id, title = "Title of $id")

class PlayQueueTest {
    /** The current video is the one in capitals. */
    private fun queue(text: String) =
        PlayQueue(text.map { video(it.lowercase()) }, text.indexOfFirst(Char::isUpperCase).coerceAtLeast(0))

    private fun PlayQueue.text() =
        videos.withIndex().joinToString("") { (i, video) -> if (i == index) video.id.uppercase() else video.id }

    @Test
    fun `goes forward and back`() {
        assertEquals("abC", queue("aBc").next(repeat = false)?.text())
        assertEquals("Abc", queue("aBc").previous()?.text())
        assertNull(queue("Abc").previous())
    }

    @Test
    fun `starts again only when it repeats`() {
        assertNull(queue("abC").next(repeat = false))
        assertEquals("Abc", queue("abC").next(repeat = true)?.text())
        assertNull(queue("A").next(repeat = true))
        assertNull(PlayQueue().next(repeat = true))
    }

    @Test
    fun `new videos come next or last`() {
        assertEquals("aBxc", queue("aBc").insertNext(video("x")).text())
        assertEquals("aBx", queue("aB").insertNext(video("x")).text())
        assertEquals("aBcx", queue("aBc").append(listOf(video("x"))).text())
        assertEquals("X", PlayQueue().insertNext(video("x")).text())
    }

    @Test
    fun `moving keeps the current video current`() {
        assertEquals("bcA", queue("Abc").move(0, 2).text())
        assertEquals("Cab", queue("abC").move(2, 0).text())
        assertEquals("Bac", queue("aBc").move(0, 1).text())
        assertEquals("caB", queue("aBc").move(2, 0).text())
        assertEquals("aBdc", queue("aBcd").move(2, 3).text())
        val queue = queue("aBc")
        assertSame(queue, queue.move(0, 3))
        assertSame(queue, queue.move(1, 1))
    }

    @Test
    fun `removing another video keeps the current one`() {
        assertEquals("Bc", queue("aBc").remove(0).text())
        assertEquals("aB", queue("aBc").remove(2).text())
        assertEquals("aBc", queue("aBc").remove(7).text())
    }

    @Test
    fun `removing the current video goes on with the next, or with the one before at the end`() {
        assertEquals("aC", queue("aBc").remove(1).text())
        assertEquals("aB", queue("abC").remove(2).text())
        assertNull(queue("A").remove(0).current)
    }

    @Test
    fun `clearing leaves what plays`() {
        assertEquals("B", queue("aBc").clear().text())
    }

    @Test
    fun `shuffling starts with what plays and loses nothing`() {
        val shuffled = queue("abcDefgh").shuffled(Random(1))
        assertEquals("d", shuffled.current?.id)
        assertEquals(0, shuffled.index)
        assertEquals("abcdefgh", shuffled.videos.map { it.id }.sorted().joinToString(""))
    }

    @Test
    fun `the same video can be in the queue twice`() {
        assertEquals("abA", queue("aBa").next(repeat = false)?.text())
        assertEquals("aB", queue("aBa").remove(2).text())
    }

    @Test
    fun `the page of a video fills in its entry`() {
        val full = video("b").copy(channelName = "Channel")
        val queue = queue("aBb").replaceCurrent(full)
        assertEquals(listOf("", "Channel", ""), queue.videos.map { it.channelName })
    }

    @Test
    fun `undo does not interrupt what plays`() {
        assertEquals("aBc", queue("B").restoredFrom(queue("aBc")).text())
        // In the meantime the next video has started.
        assertEquals("abC", queue("C").restoredFrom(queue("aBc")).text())
        // What plays now was not in the old queue.
        assertEquals("aBXc", queue("X").restoredFrom(queue("aBc")).text().replaceFirst('b', 'B'))
        assertEquals("aBc", PlayQueue().restoredFrom(queue("aBc")).text())
    }

    @Test
    fun `the list of a video comes around it`() {
        val source = OpenList("PLx", "d")
        val list = "abcd".map { video(it.toString()) }
        val playing = video("b").copy(channelName = "Channel")
        val queue = PlayQueue(listOf(playing, video("x"), video("c"))).within(list, source)
        // What was added while the list was loading is kept.
        assertEquals("aBcdx", queue.text())
        assertEquals(playing, queue.current)
        assertEquals(source, queue.source)
        assertEquals("Xabcd", queue("X").within(list, source).text())
    }

    @Test
    fun `the list goes on behind what was added, without repeating anything`() {
        val queue = queue("aBcx").copy(source = OpenList("PLx", "c")).shuffled(Random(1))
        val longer = queue.continued(listOf(video("a"), video("d"), video("e")))
        assertEquals(queue.text() + "de", longer.text())
        assertEquals(OpenList("PLx", "e"), longer.source)
        assertNull(longer.continued(listOf(video("a"))).source)
        assertNull(longer.continued(emptyList()).source)
        assertNull(longer.clear().source)
    }

    @Test
    fun `undo finds the right one of two equal videos`() {
        assertEquals("abA", queue("A").restoredFrom(queue("abA")).text())
    }

    @Test
    fun `a queue made by hand stays one until nothing of it is left`() {
        val made = queue("aBcd").copy(byHand = true)
        val changed = listOf(
            made.next(repeat = false), made.previous(), made.insertNext(video("x")), made.append(listOf(video("x"))), made.move(0, 2),
            made.remove(0), made.shuffled(), made.replaceCurrent(video("x")), queue("B").restoredFrom(made),
        )
        assertEquals(List(changed.size) { true }, changed.map { it?.byHand })
        assertFalse(made.clear().byHand)
        assertFalse(queue("aB").append(listOf(video("x"))).byHand)
    }
}
