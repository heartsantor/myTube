package io.github.heartsantor.mytube.ui.shorts

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortsBreakTest {
    private val timeForBreak = ShortsBreak()

    @Test
    fun `the running Short may come to its end`() {
        assertFalse(timeForBreak.isDue(over = false, round = "a" to 0))
        assertFalse(timeForBreak.isDue(over = true, round = "a" to 0))
        assertFalse(timeForBreak.isDue(over = true, round = "a" to 0))
        assertTrue("it starts again", timeForBreak.isDue(over = true, round = "a" to 1))
    }

    @Test
    fun `the next Short does not start`() {
        timeForBreak.isDue(over = true, round = "a" to 0)
        assertTrue(timeForBreak.isDue(over = true, round = "b" to 0))
    }

    @Test
    fun `comes at once when nothing is running`() = assertTrue(timeForBreak.isDue(over = true, round = null))

    @Test
    fun `more time starts over`() {
        timeForBreak.isDue(over = true, round = "a" to 0)
        timeForBreak.isDue(over = true, round = "b" to 0)
        assertFalse(timeForBreak.isDue(over = false, round = "b" to 0))
        assertFalse(timeForBreak.isDue(over = true, round = "c" to 0))
    }
}
