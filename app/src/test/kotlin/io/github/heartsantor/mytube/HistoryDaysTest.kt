package io.github.heartsantor.mytube

import io.github.heartsantor.mytube.data.WatchedVideo
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.VideoProgress
import io.github.heartsantor.mytube.ui.library.groupByDay
import io.github.heartsantor.mytube.ui.library.itemsBefore
import io.github.heartsantor.mytube.ui.library.momentsOf
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryDaysTest {
    private val dhaka = ZoneId.of("Asia/Dhaka")
    private val today = LocalDate.of(2026, 5, 4)

    private fun watched(id: String, hour: Int, minute: Int = 0, day: LocalDate = today, short: Boolean = false) = WatchedVideo(
        Video(id, "Title $id", isShort = short),
        VideoProgress(0, 0),
        ZonedDateTime.of(day, LocalTime.of(hour, minute), dhaka).toInstant().toEpochMilli(),
    )

    @Test
    fun `a day starts at midnight where the user is`() {
        val days = groupByDay(listOf(watched("b", 0, 1), watched("a", 23, 59, today.minusDays(1))), dhaka)
        assertEquals(listOf(today, today.minusDays(1)), days.map { it.date })

        // The same two moments are on one day in London.
        assertEquals(1, groupByDay(listOf(watched("b", 0, 1), watched("a", 23, 59, today.minusDays(1))), ZoneId.of("Europe/London")).size)
    }

    @Test
    fun `a range of days ends with its last day`() {
        val (from, until) = momentsOf(today.minusDays(1), today, dhaka)
        val inside = listOf(watched("a", 0, day = today.minusDays(1)), watched("b", 23, 59)).map { it.watchedAt }
        val outside = listOf(watched("c", 23, 59, today.minusDays(2)), watched("d", 0, day = today.plusDays(1))).map { it.watchedAt }
        assertEquals(listOf(true, true, false, false), (inside + outside).map { it in from until until })
        assertEquals("the day when the clocks change", 23, TimeUnit.MILLISECONDS.toHours(momentsOf(LocalDate.of(2026, 3, 29), zone = ZoneId.of("Europe/Berlin")).let { it.second - it.first }))
    }

    @Test
    fun `shorts are kept apart and the order stays`() {
        val day = groupByDay(
            listOf(watched("v2", 12), watched("s2", 11, short = true), watched("v1", 10), watched("s1", 9, short = true)), dhaka,
        ).single()
        assertEquals(listOf("v2", "v1"), day.videos.map { it.video.id })
        assertEquals(listOf("s2", "s1"), day.shorts.map { it.video.id })
    }

    @Test
    fun `a video is there once for every day it was watched`() {
        val days = groupByDay(listOf(watched("a", 12), watched("a", 11), watched("b", 10), watched("a", 9, day = today.minusDays(1))), dhaka)
        assertEquals(listOf(listOf("a", "b"), listOf("a")), days.map { day -> day.videos.map { it.video.id } })
    }

    @Test
    fun `counts the items above a day`() {
        val days = groupByDay(
            listOf(
                watched("a", 12), watched("b", 11), watched("s1", 10, short = true), watched("s2", 9, short = true),
                watched("c", 12, day = today.minusDays(1)),
                watched("d", 12, day = today.minusDays(5)),
            ),
            dhaka,
        )
        assertEquals(0, days.itemsBefore(today))
        assertEquals("a heading, two videos and one row of Shorts", 4, days.itemsBefore(today.minusDays(1)))
        assertEquals(6, days.itemsBefore(today.minusDays(5)))
    }

    @Test
    fun `an empty history has no days`() = assertTrue(groupByDay(emptyList(), dhaka).isEmpty())
}
