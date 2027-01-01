package io.github.heartsantor.mytube.notify

import io.github.heartsantor.mytube.data.ContentFilter
import io.github.heartsantor.mytube.data.LibraryRepository
import io.github.heartsantor.mytube.data.Notifications
import io.github.heartsantor.mytube.data.local.Bell
import io.github.heartsantor.mytube.data.local.SubscriptionEntity
import io.github.heartsantor.mytube.data.settings.SettingsStore
import io.github.heartsantor.mytube.data.settings.ShortsPlace
import io.github.heartsantor.mytube.model.Video
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** @param reason why the first of the [failed] channels did not answer */
class CheckResult(val channels: Int, val failed: Int, val reason: Exception? = null) {
    val allFailed get() = channels > 0 && failed == channels
}

/** Looks for new uploads, for the page "Subscriptions" as well as in the background. */
class NewVideos(
    private val library: LibraryRepository,
    private val notifications: Notifications,
    private val reminders: VideoReminders,
    private val marks: FeedMarks,
    private val settings: SettingsStore,
    private val filter: Flow<ContentFilter>,
) {
    /** Two checks side by side would ask YouTube for everything twice. */
    private val checking = Mutex()

    suspend fun isDue(): Boolean = isCheckDue(library.subscriptions.first(), marks.checkedAt(), System.currentTimeMillis())

    /** Returns null without checking when that is not needed. Home and "Subscriptions" may both ask at the same time. */
    suspend fun checkIfDue(onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }): CheckResult? =
        checking.withLock { if (isDue()) checkNow(onProgress = onProgress) else null }

    /** @param onNews gets what the user wanted to hear about. It is in the list behind the bell already. */
    suspend fun check(
        onlyWithBell: Boolean = false,
        onNews: suspend (List<ChannelNews>) -> Unit = {},
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): CheckResult = checking.withLock { checkNow(onlyWithBell, onNews, onProgress) }

    private suspend fun checkNow(
        onlyWithBell: Boolean = false,
        onNews: suspend (List<ChannelNews>) -> Unit = {},
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): CheckResult {
        val startedAt = System.currentTimeMillis()
        val allowed = filter.first()
        val known = library.newestUploads.first().keys
        val found = ConcurrentHashMap<SubscriptionEntity, List<Video>>()
        val reasons = ConcurrentLinkedQueue<Exception>()
        var channels = 0
        val failed = try {
            library.refreshFeed(
                onlyNotifying = onlyWithBell,
                onNew = { channel, videos ->
                    if (channel.rings && settings.current.newVideoAlerts) {
                        val news = videos.filter { channel.ringsFor(it) && isNews(it, channel, channel.channelId !in known, startedAt) && allowed.allows(it, ShortsPlace.SUBSCRIPTIONS) }
                        val (planned, published) = news.partition(Video::isUpcoming)
                        // A planned video becomes interesting when it starts.
                        planned.forEach { reminders.add(it, requested = false) }
                        if (published.isNotEmpty()) {
                            notifications.add(published)
                            found[channel] = published
                        }
                    }
                },
                onFailure = reasons::add,
                onProgress = { done, total ->
                    channels = total
                    onProgress(done, total)
                },
            )
        } finally {
            // Android may end a check halfway, and the next one does not find the same videos again.
            if (found.isNotEmpty()) withContext(NonCancellable) { onNews(groupNews(found)) }
        }
        val result = CheckResult(channels, failed, reasons.peek())
        if (!onlyWithBell && !result.allFailed) marks.setCheckedAt(startedAt)
        return result
    }

    /** A bell would do nothing while the check in the background is off, so the first one starts it. */
    suspend fun setBell(channelIds: Collection<String>, bell: Bell) {
        channelIds.forEach { library.setBell(it, bell) }
        if (bell != Bell.OFF && !settings.current.newVideoAlerts) settings.update { it.copy(newVideoAlerts = true) }
    }
}
