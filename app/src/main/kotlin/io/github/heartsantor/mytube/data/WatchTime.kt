package io.github.heartsantor.mytube.data

import androidx.compose.runtime.Immutable
import io.github.heartsantor.mytube.data.local.AppDatabase
import io.github.heartsantor.mytube.data.local.DayTotal
import io.github.heartsantor.mytube.data.settings.SettingsStore
import io.github.heartsantor.mytube.model.Video
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate

/** Counts the minutes really spent watching, for the statistics and the reminders to take a break. */
class WatchTime(private val db: AppDatabase, private val settings: SettingsStore) {

    /** @param ms time on the clock, not in the video: an hour at double speed is half an hour */
    suspend fun add(video: Video, ms: Long) {
        if (!settings.savesHistory || ms <= 0) return
        db.watchTime().add(LocalDate.now().toEpochDay(), video.id, video.isShort, ms, System.currentTimeMillis())
    }

    /** Only days on which something was watched, oldest first. */
    fun days(count: Int): Flow<List<DayTotal>> =
        db.watchTime().observeDays(LocalDate.now().toEpochDay() - count + 1)

    /** The week that ends with [today]. */
    fun week(today: LocalDate): Flow<WatchWeek> = today.toEpochDay().let { day ->
        db.watchTime().observeDays(day - 13).map { WatchWeek.of(it, day) }
    }
}

/**
 * Seven days of watching, in milliseconds.
 *
 * @param days oldest first, the last one is today; also those on which nothing was watched
 * @param average per day since the first video, so that a new user does not see a tiny number
 * @param change of the average against the week before, or null when nothing was watched then
 */
@Immutable
data class WatchWeek(val days: List<DayTotal>, val average: Long, val shortsAverage: Long, val change: Long?) {
    val today get() = days.last().watchedMs
    val isEmpty get() = days.all { it.watchedMs == 0L }

    companion object {
        /** @param rows the days on which something was watched, two weeks back */
        internal fun of(rows: List<DayTotal>, today: Long): WatchWeek {
            val byDay = rows.associateBy { it.day }
            val first = rows.minOfOrNull { it.day } ?: today
            fun week(last: Long) = (last - 6..last).map { byDay[it] ?: DayTotal(it, 0, 0) }
            fun List<DayTotal>.average(value: (DayTotal) -> Long) = sumOf(value) / count { it.day >= first }.coerceAtLeast(1)

            val days = week(today)
            val before = week(today - 7)
            val average = days.average { it.watchedMs }
            return WatchWeek(
                days = days,
                average = average,
                shortsAverage = days.average { it.shortsMs },
                change = if (before.any { it.watchedMs > 0 }) average - before.average { it.watchedMs } else null,
            )
        }
    }
}
