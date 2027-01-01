package io.github.heartsantor.mytube

import io.github.heartsantor.mytube.data.WatchWeek
import io.github.heartsantor.mytube.data.local.DayTotal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val TODAY = 20_000L
private const val MINUTE = 60_000L

class WatchWeekTest {
    private fun day(ago: Int, minutes: Int, shorts: Int = 0) = DayTotal(TODAY - ago, minutes * MINUTE, shorts * MINUTE)

    @Test
    fun `nothing watched yet`() {
        val week = WatchWeek.of(emptyList(), TODAY)
        assertTrue(week.isEmpty)
        assertEquals(7, week.days.size)
        assertEquals(0L, week.average)
        assertNull(week.change)
    }

    @Test
    fun `fills the days without a video`() {
        val week = WatchWeek.of(listOf(day(8, 70), day(3, 50), day(0, 20)), TODAY)
        assertEquals(listOf(0L, 0, 0, 50, 0, 0, 20), week.days.map { it.watchedMs / MINUTE })
        assertEquals((TODAY - 6..TODAY).toList(), week.days.map { it.day })
        assertEquals(20 * MINUTE, week.today)
        assertEquals(10 * MINUTE, week.average)
    }

    @Test
    fun `a new user gets the average of the days so far`() {
        val week = WatchWeek.of(listOf(day(1, 30, shorts = 10), day(0, 10)), TODAY)
        assertEquals(20 * MINUTE, week.average)
        assertEquals(5 * MINUTE, week.shortsAverage)
        assertNull(week.change)
    }

    @Test
    fun `compares with the week before`() {
        val rows = (0..13).map { day(it, if (it < 7) 30 else 45) }.reversed()
        assertEquals(-15 * MINUTE, WatchWeek.of(rows, TODAY).change)
        // The app was new then, so only the days from the first video on count.
        assertEquals(-60 * MINUTE, WatchWeek.of(listOf(day(7, 60)), TODAY).change)
    }
}
