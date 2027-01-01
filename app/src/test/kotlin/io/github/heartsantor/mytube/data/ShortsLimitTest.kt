package io.github.heartsantor.mytube.data

import io.github.heartsantor.mytube.data.local.DayTotal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortsLimitTest {
    private fun minutes(count: Int) = count * 60_000L
    private val saved = listOf(DayTotal(TODAY, watchedMs = minutes(90), shortsMs = minutes(20)))

    @Test
    fun `only the Shorts of today count`() {
        val other = DayTotal(TODAY - 1, watchedMs = minutes(200), shortsMs = minutes(200))
        assertEquals(minutes(20), shortsToday(TODAY, 30, saved + other, ShortsDay(TODAY)).watchedMs)
        assertEquals(0L, shortsToday(TODAY, 30, listOf(other), ShortsDay(TODAY)).watchedMs)
    }

    @Test
    fun `is over when the time is reached`() {
        assertFalse(shortsToday(TODAY, 21, saved, ShortsDay(TODAY)).isOver)
        assertTrue(shortsToday(TODAY, 20, saved, ShortsDay(TODAY)).isOver)
        assertTrue("no Shorts at all", shortsToday(TODAY, 0, emptyList(), ShortsDay(TODAY)).isOver)
        assertFalse("without a limit", ShortsToday(watchedMs = minutes(600)).isOver)
    }

    @Test
    fun `counts what the history does not know`() =
        assertTrue(shortsToday(TODAY, 30, saved, ShortsDay(TODAY, unsavedMs = minutes(10))).isOver)

    @Test
    fun `more time lasts until it is used up`() {
        val allowed = ShortsDay(TODAY, allowedMs = minutes(35))
        assertFalse(shortsToday(TODAY, 20, saved, allowed).isOver)
        assertTrue(shortsToday(TODAY, 20, listOf(DayTotal(TODAY, 0, minutes(35))), allowed).isOver)
    }

    @Test
    fun `a new day starts from nothing`() {
        val yesterday = ShortsDay(TODAY - 1, unsavedMs = minutes(30), allowedMs = minutes(60), done = true)
        assertEquals(ShortsToday(watchedMs = 0, limitMs = minutes(20)), shortsToday(TODAY, 20, emptyList(), yesterday))
    }

    private companion object {
        const val TODAY = 20_000L
    }
}
