package io.github.heartsantor.mytube.player

import androidx.compose.runtime.Immutable
import io.github.heartsantor.mytube.data.settings.Settings
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/** Something the user asked to be reminded of. The video waits until it is answered. */
@Immutable
sealed interface Reminder {
    /** @param watchedMin how long the user has been watching without a longer pause */
    data class TakeBreak(val watchedMin: Int) : Reminder
    data object Bedtime : Reminder
}

/** Decides when a reminder is due. Has no clock of its own: [tick] tells it the time. */
internal class Reminders {
    private var watchedMs = 0L
    private var breakDueMs = 0L
    private var lastTickMs: Long? = null
    private var bedtimeQuietUntilMs = 0L
    /** What was playing just before bedtime. */
    private var eveningVideo: String? = null

    /**
     * To be called regularly while a video plays and can be seen.
     *
     * @param nowMs time of the system clock
     * @param minuteOfDay minutes since midnight
     * @param video id of what is playing, or null if it has no end
     */
    fun tick(nowMs: Long, minuteOfDay: Int, settings: Settings, video: String? = null): Reminder? {
        val sinceLastMs = lastTickMs?.let { nowMs - it } ?: 0
        lastTickMs = nowMs
        // A longer pause was a break already.
        if (sinceLastMs !in 0..PAUSE_IS_BREAK_MS) restartBreak() else watchedMs += sinceLastMs.coerceAtMost(LONGEST_TICK_MS)

        val bedtime = isBedtimeDue(nowMs, minuteOfDay, settings, video)
        val breakEveryMs = settings.breakEveryMin?.takeIf { it > 0 }?.let { TimeUnit.MINUTES.toMillis(it.toLong()) }
        return when {
            bedtime -> Reminder.Bedtime
            breakEveryMs != null && watchedMs >= maxOf(breakEveryMs, breakDueMs) ->
                Reminder.TakeBreak(TimeUnit.MILLISECONDS.toMinutes(watchedMs).toInt())
            else -> null
        }
    }

    private fun isBedtimeDue(nowMs: Long, minuteOfDay: Int, settings: Settings, video: String?): Boolean {
        if (nowMs < bedtimeQuietUntilMs || !isBedtime(minuteOfDay, settings)) {
            eveningVideo = video
            return false
        }
        return !settings.bedtimeAfterVideo || video == null || video != eveningVideo
    }

    /** @param snooze asks again in a few minutes instead of next time */
    fun dismiss(reminder: Reminder, snooze: Boolean, nowMs: Long) {
        when (reminder) {
            is Reminder.TakeBreak -> if (snooze) breakDueMs = watchedMs + SNOOZE_MS else restartBreak()
            Reminder.Bedtime -> bedtimeQuietUntilMs = nowMs + if (snooze) SNOOZE_MS else REST_OF_NIGHT_MS
        }
    }

    private fun restartBreak() {
        watchedMs = 0
        breakDueMs = 0
    }

    private companion object {
        val PAUSE_IS_BREAK_MS = TimeUnit.MINUTES.toMillis(30)
        /** Ticks come at least every minute; anything longer was spent in a pause. */
        val LONGEST_TICK_MS = TimeUnit.MINUTES.toMillis(1)
        val SNOOZE_MS = TimeUnit.MINUTES.toMillis(15)
        val REST_OF_NIGHT_MS = TimeUnit.HOURS.toMillis(12)
    }
}

/** [Reminders.tick] for this moment. */
internal fun Reminders.tickNow(settings: Settings, video: String? = null): Reminder? {
    val time = LocalTime.now()
    return tick(System.currentTimeMillis(), time.hour * 60 + time.minute, settings, video)
}

/** Bedtime usually runs past midnight, so its end can be before its start. */
internal fun isBedtime(minuteOfDay: Int, settings: Settings): Boolean {
    val start = settings.bedtimeStartMin ?: return false
    val end = settings.bedtimeEndMin ?: return false
    return if (start <= end) minuteOfDay in start..<end else minuteOfDay >= start || minuteOfDay < end
}
