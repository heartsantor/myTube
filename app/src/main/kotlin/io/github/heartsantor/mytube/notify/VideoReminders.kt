package io.github.heartsantor.mytube.notify

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.heartsantor.mytube.App
import io.github.heartsantor.mytube.model.Video
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** Tells the user a few minutes before a premiere or a planned stream starts. */
class VideoReminders(context: Context) {
    private val context = context.applicationContext

    /** Getting it starts WorkManager, so this waits until a reminder is needed. */
    private val work by lazy { WorkManager.getInstance(this.context) }

    /** Ids of the videos a reminder is set for. */
    val videoIds: Flow<Set<String>> = flow { emitAll(work.getWorkInfosByTagFlow(TAG)) }
        .map { reminders ->
            reminders.filterNot { it.state.isFinished }
                .flatMapTo(HashSet()) { it.tags.filter { tag -> tag.startsWith(VIDEO) } }
                .mapTo(HashSet()) { it.removePrefix(VIDEO) }
        }
        .flowOn(Dispatchers.Default)

    /**
     * Sets a reminder, or moves the one there is.
     *
     * @param requested false when the bell of the channel is the reason; then it has to be on at the start as well
     */
    suspend fun add(video: Video, requested: Boolean = true) = withContext(Dispatchers.Default) {
        val start = video.publishedAt ?: return@withContext
        val old = pending(video.id)
        if (!requested && old != null && START + start in old) return@withContext
        val asked = requested || old != null && BELL !in old
        val reminder = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(reminderDelay(start, System.currentTimeMillis()), TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(ReminderWorker.VIDEO to video.toJson(), ReminderWorker.REQUESTED to asked))
            .addTag(TAG)
            .addTag(VIDEO + video.id)
            .addTag(START + start)
            .apply { if (!asked) addTag(BELL) }
            .build()
        work.enqueueUniqueWork(VIDEO + video.id, ExistingWorkPolicy.REPLACE, reminder)
    }

    /** To be called when the start of [video] may have changed. Without a reminder nothing happens. */
    suspend fun follow(video: Video) {
        if (pending(video.id) != null) add(video, requested = false)
    }

    /** The tags of the reminder that is set for this video. */
    private suspend fun pending(videoId: String): Set<String>? =
        work.getWorkInfosForUniqueWorkFlow(VIDEO + videoId).first().find { !it.state.isFinished }?.tags

    suspend fun remove(videoId: String) = withContext(Dispatchers.Default) { work.cancelUniqueWork(VIDEO + videoId) }

    private companion object {
        const val TAG = "reminder"
        const val VIDEO = "reminder:"
        const val START = "start:"
        const val BELL = "bell"
    }
}

private val LEAD_MS = TimeUnit.MINUTES.toMillis(5)
private val LATE_MS = TimeUnit.HOURS.toMillis(3)

fun reminderDelay(start: Long, now: Long): Long = (start - LEAD_MS - now).coerceAtLeast(0)

/** After a night with the phone switched off, "started at 20:00" would only confuse. */
fun isReminderLate(start: Long, now: Long): Boolean = now - start > LATE_MS

class ReminderWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val container = App.container(applicationContext)
        val video = videoFromJson(inputData.getString(VIDEO) ?: return Result.failure())
        val wanted = inputData.getBoolean(REQUESTED, true) ||
            container.settings.current.newVideoAlerts && container.library.subscription(video.channelId).first()?.ringsFor(video) == true &&
            !container.isHidden(video)
        if (wanted) {
            // Android may not be allowed to show anything, but the page behind the bell can.
            container.notifications.add(listOf(video))
            container.notifier.showReminder(video)
        }
        return Result.success()
    }

    companion object {
        const val VIDEO = "video"
        const val REQUESTED = "requested"
    }
}
