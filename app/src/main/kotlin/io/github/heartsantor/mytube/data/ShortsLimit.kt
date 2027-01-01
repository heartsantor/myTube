package io.github.heartsantor.mytube.data

import androidx.compose.runtime.Immutable
import io.github.heartsantor.mytube.data.local.DayTotal
import io.github.heartsantor.mytube.data.settings.SettingsStore
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** The time spent on Shorts today, and how much somebody has allowed themselves. */
@Immutable
data class ShortsToday(
    val watchedMs: Long = 0,
    /** Null without a limit. */
    val limitMs: Long? = null,
    /** The user does not want to be asked for more time today. */
    val done: Boolean = false,
) {
    val isOver get() = limitMs != null && watchedMs >= limitMs
}

/** What the history does not know about a day. It is forgotten when the app ends. */
internal data class ShortsDay(
    val day: Long,
    /** Watched while nothing was remembered. */
    val unsavedMs: Long = 0,
    /** More time than in the settings, after "15 more minutes". */
    val allowedMs: Long = 0,
    val done: Boolean = false,
)

internal fun shortsToday(today: Long, limitMin: Int, saved: List<DayTotal>, known: ShortsDay): ShortsToday {
    val day = known.takeIf { it.day == today } ?: ShortsDay(today)
    return ShortsToday(
        watchedMs = (saved.find { it.day == today }?.shortsMs ?: 0) + day.unsavedMs,
        limitMs = maxOf(TimeUnit.MINUTES.toMillis(limitMin.toLong()), day.allowedMs),
        done = day.done,
    )
}

/** Watches over the setting "Limit for Shorts". */
class ShortsLimit(private val settings: SettingsStore, private val watchTime: WatchTime) {
    private val day = MutableStateFlow(ShortsDay(today()))

    val today: Flow<ShortsToday> = settings.settings.map { it.shortsLimitMin }.distinctUntilChanged().flatMapLatest { limitMin ->
        // Most people have no limit, and then the time is nobody's business.
        if (limitMin == null) flowOf(ShortsToday())
        else combine(watchTime.days(1), day) { saved, known -> shortsToday(today(), limitMin, saved, known) }
    }.distinctUntilChanged()

    /** The history counts by itself, as long as it is on. */
    fun count(ms: Long) {
        if (!settings.savesHistory) change { it.copy(unsavedMs = it.unsavedMs + ms) }
    }

    fun allowMore(now: ShortsToday, minutes: Int) =
        change { it.copy(allowedMs = now.watchedMs + TimeUnit.MINUTES.toMillis(minutes.toLong()), done = false) }

    fun finishToday() = change { it.copy(done = true) }

    private fun change(block: (ShortsDay) -> ShortsDay) {
        val today = today()
        day.update { known -> block(known.takeIf { it.day == today } ?: ShortsDay(today)) }
    }

    private fun today() = LocalDate.now().toEpochDay()
}
