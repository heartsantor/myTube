package io.github.heartsantor.mytube.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.heartsantor.mytube.data.WatchedVideo
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** What was watched on one day. Shorts are kept apart, because there can be a hundred of them. */
@Immutable
data class HistoryDay(val date: LocalDate, val videos: List<WatchedVideo>, val shorts: List<WatchedVideo>)

/** Keeps the order of [entries], which is newest first. Of a video that is there twice on a day, the newer one stays. */
fun groupByDay(entries: List<WatchedVideo>, zone: ZoneId = ZoneId.systemDefault()): List<HistoryDay> =
    entries.groupBy { Instant.ofEpochMilli(it.watchedAt).atZone(zone).toLocalDate() }.map { (date, watched) ->
        val (shorts, videos) = watched.distinctBy { it.video.id }.partition { it.video.isShort }
        HistoryDay(date, videos, shorts)
    }

/** How many items of the list come before the heading of [date]: headings, videos and one row for the Shorts of a day. */
fun List<HistoryDay>.itemsBefore(date: LocalDate): Int =
    takeWhile { it.date > date }.sumOf { day -> 1 + day.videos.size + if (day.shorts.isEmpty()) 0 else 1 }

/** Also right when the page was left open over night. */
@Composable
internal fun rememberToday(): LocalDate {
    var today by remember { mutableStateOf(LocalDate.now()) }
    LifecycleResumeEffect(Unit) {
        today = LocalDate.now()
        onPauseOrDispose { }
    }
    return today
}
