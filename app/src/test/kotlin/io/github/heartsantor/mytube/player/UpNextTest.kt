package io.github.heartsantor.mytube.player

import io.github.heartsantor.mytube.model.Video
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpNextTest {
    private fun after(
        paused: Boolean = false,
        sleepAtEnd: Boolean = false,
        inQueue: Boolean = false,
        suggestion: Boolean = true,
        autoplay: Boolean = true,
        visible: Boolean = true,
    ) = afterEnd(paused, sleepAtEnd, inQueue, suggestion, autoplay, visible)

    @Test
    fun `a related video gets a countdown, but only if somebody can see it`() {
        assertEquals(AfterEnd.COUNT_DOWN, after())
        assertEquals(AfterEnd.PLAY_NEXT, after(visible = false))
    }

    @Test
    fun `a queue goes on at once, even without autoplay`() {
        assertEquals(AfterEnd.PLAY_NEXT, after(inQueue = true))
        assertEquals(AfterEnd.PLAY_NEXT, after(inQueue = true, autoplay = false))
    }

    @Test
    fun `stops when nothing is wanted or there is nothing`() {
        assertEquals(AfterEnd.STOP, after(autoplay = false))
        assertEquals(AfterEnd.STOP, after(autoplay = false, visible = false))
        assertEquals(AfterEnd.STOP, after(suggestion = false))
        assertEquals(AfterEnd.STOP, after(suggestion = false, visible = false))
    }

    @Test
    fun `the sleep timer comes first`() {
        assertEquals(AfterEnd.STOP, after(sleepAtEnd = true, inQueue = true))
        assertEquals(AfterEnd.STOP, after(sleepAtEnd = true))
    }

    @Test
    fun `nothing starts by itself while the player is paused`() {
        assertEquals(AfterEnd.STOP, after(paused = true))
        assertEquals(AfterEnd.STOP, after(paused = true, inQueue = true))
        assertEquals(AfterEnd.STOP, after(paused = true, inQueue = true, visible = false))
    }

    private fun suggested(
        vararg related: Video,
        played: Set<String> = emptySet(),
        watched: Set<String> = emptySet(),
        allowed: (Video) -> Boolean = { true },
    ) = suggestion(related.toList(), played, watched, allowed)?.id

    @Test
    fun `suggests the first related video that is new`() {
        assertEquals("b", suggested(video("a"), video("b"), video("c"), watched = setOf("a")))
    }

    @Test
    fun `goes on with a known video rather than stopping, but not with one of this session`() {
        val watched = setOf("a", "b", "c")
        assertEquals("b", suggested(video("a"), video("b"), video("c"), played = setOf("a"), watched = watched))
        assertNull(suggested(video("a"), video("b"), played = setOf("a", "b"), watched = watched))
    }

    @Test
    fun `never suggests streams, short videos or what is hidden`() {
        val live = video("a").copy(isLive = true)
        val short = video("b").copy(isShort = true)
        assertNull(suggested(live, short, video("c"), allowed = { it.id != "c" }))
        assertNull(suggested())
    }
}
