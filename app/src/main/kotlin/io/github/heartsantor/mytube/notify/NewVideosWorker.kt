package io.github.heartsantor.mytube.notify

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.heartsantor.mytube.App
import io.github.heartsantor.mytube.data.settings.Settings
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.withIndex

/** Looks for new videos of the channels whose bell is on, every few hours. */
class NewVideosWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val container = App.container(applicationContext)
        if (!container.settings.current.newVideoAlerts) return Result.success()
        val check = container.newVideos.check(onlyWithBell = true, onNews = container.notifier::showNewVideos)
        if (check.allFailed && runAttemptCount < 2) return Result.retry()
        // Android counts a day from the end of this check, so the time of day would slip a little every time.
        val schedule = Schedule(container.settings.current)
        if (schedule.on && schedule.everyHours == ONCE_A_DAY) start(applicationContext, schedule)
        return Result.success()
    }

    companion object {
        private const val NAME = "new-videos"

        private data class Schedule(val on: Boolean, val everyHours: Int, val wifiOnly: Boolean, val atMin: Int) {
            constructor(settings: Settings) : this(settings.newVideoAlerts, settings.alertsEveryHours, settings.alertsOnWifiOnly, settings.alertsAtMin)
        }

        /** The only place that starts and stops the check. It follows the settings for as long as the app runs. */
        suspend fun schedule(context: Context, settings: Flow<Settings>) {
            // Televisions have no list of notifications.
            val screen = context.getSystemService(UiModeManager::class.java).currentModeType
            if (screen == Configuration.UI_MODE_TYPE_TELEVISION) return
            // While the app starts, the processor has more urgent things to do.
            delay(5.seconds)
            settings.map(::Schedule)
                .distinctUntilChanged()
                .withIndex()
                .collect { (changes, schedule) ->
                    when {
                        schedule.on -> start(context, schedule)
                        // At the start of the app nothing is running that would have to be stopped.
                        changes > 0 -> WorkManager.getInstance(context).cancelUniqueWork(NAME)
                    }
                }
        }

        private fun start(context: Context, schedule: Schedule) {
            val network = if (schedule.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
            val check = PeriodicWorkRequestBuilder<NewVideosWorker>(schedule.everyHours.coerceAtLeast(1).toLong(), TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(network).setRequiresBatteryNotLow(true).build())
                .setBackoffCriteria(BackoffPolicy.LINEAR, 30, TimeUnit.MINUTES)
                .apply {
                    if (schedule.everyHours == ONCE_A_DAY) setNextScheduleTimeOverride(nextTime(schedule.atMin, ZonedDateTime.now()).toInstant().toEpochMilli())
                }
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, check)
        }
    }
}
