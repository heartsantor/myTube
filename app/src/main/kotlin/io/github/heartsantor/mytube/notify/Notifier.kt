package io.github.heartsantor.mytube.notify

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import coil3.transform.CircleCropTransformation
import io.github.heartsantor.mytube.MainActivity
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.settings.SettingsStore
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.widget.loadPicture
import java.time.LocalTime

/** Puts new videos and reminders into Android's list of notifications. */
@SuppressLint("MissingPermission") // Every function that shows something asks areNotificationsEnabled() first.
class Notifier(context: Context, private val settings: SettingsStore) {
    private val context = context.applicationContext
    private val manager = NotificationManagerCompat.from(this.context)

    /** @param news not more than a check has found, sorted by [groupNews] */
    suspend fun showNewVideos(news: List<ChannelNews>) {
        if (news.isEmpty() || !manager.areNotificationsEnabled()) return
        if (news.size > MAX_NOTIFICATIONS) {
            clearNewVideos()
            manager.notify(SUMMARY, summary(news).build())
            return
        }
        // The last one comes to the top.
        news.asReversed().forEach { manager.notify(it.channel.channelId, NEW_VIDEO, newVideo(it)) }
        manager.notify(SUMMARY, summary(news).setGroup(GROUP).setGroupSummary(true).build())
    }

    suspend fun showReminder(video: Video) {
        if (!manager.areNotificationsEnabled()) return
        val start = video.publishedAt ?: return
        val now = System.currentTimeMillis()
        if (isReminderLate(start, now)) return
        val text = if (start > now) R.string.notification_starts_at else R.string.notification_started_at
        val notification = video(CHANNEL_REMINDERS, R.string.channel_reminders, video, tag = video.id)
            .setContentText("${video.channelName} · ${context.getString(text, DateUtils.formatDateTime(context, start, DateUtils.FORMAT_SHOW_TIME))}")
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        manager.notify(video.id, REMINDER, notification)
    }

    /** Takes a notification away after one of its buttons was used. */
    fun dismiss(tag: String) {
        manager.cancel(tag, NEW_VIDEO)
        manager.cancel(tag, REMINDER)
        // Android leaves the frame of a group behind when an app takes out the last one.
        val others = manager.activeNotifications.filter { it.tag != tag }
        if (others.none { it.id == NEW_VIDEO } && others.any { it.id == SUMMARY && NotificationCompat.isGroupSummary(it.notification) }) {
            manager.cancel(SUMMARY)
        }
    }

    fun clearNewVideos() {
        manager.activeNotifications.filter { it.id == NEW_VIDEO }.forEach { manager.cancel(it.tag, NEW_VIDEO) }
        manager.cancel(SUMMARY)
    }

    private suspend fun newVideo(news: ChannelNews) = news.videos.first().let { video ->
        val name = if (video.isLive) context.getString(R.string.notification_live, news.channel.name) else news.channel.name
        val others = news.videos.size - 1
        video(CHANNEL_NEW_VIDEOS, R.string.home_new_videos, video, tag = news.channel.channelId)
            .setContentText(if (others == 0) name else context.resources.getQuantityString(R.plurals.notification_and_more, others, name, others))
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setGroup(GROUP)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
            .addAction(0, context.getString(R.string.watch_later), NotificationReceiver.watchLater(context, video, news.channel.channelId))
            .build()
    }

    /** Everything one video has in common, however it came into the list. */
    private suspend fun video(channelId: String, @StringRes channelName: Int, video: Video, tag: String): NotificationCompat.Builder {
        val open = MainActivity.opening(context, Intent(Intent.ACTION_VIEW, video.url.toUri()).putExtra(EXTRA_TAG, tag))
        val avatar = image(video.channelAvatar, round = true)
        return builder(channelId, channelName)
            .setContentTitle(video.title)
            .setLargeIcon(avatar)
            .setStyle(image(video.thumbnail, round = false)?.let { NotificationCompat.BigPictureStyle().bigPicture(it).bigLargeIcon(avatar) })
            .setContentIntent(open)
            .addAction(0, context.getString(R.string.play), open)
    }

    private fun summary(news: List<ChannelNews>): NotificationCompat.Builder {
        val count = news.sumOf { it.videos.size }
        val lines = NotificationCompat.InboxStyle()
        news.take(MAX_NOTIFICATIONS).forEach { lines.addLine("${it.channel.name}: ${it.videos.first().title}") }
        return builder(CHANNEL_NEW_VIDEOS, R.string.home_new_videos)
            .setContentTitle(context.resources.getQuantityString(R.plurals.notification_new_videos, count, count))
            .setContentText(news.joinToString { it.channel.name })
            .setStyle(lines)
            .setContentIntent(MainActivity.opening(context, Intent(MainActivity.ACTION_OPEN_NOTIFICATIONS)))
    }

    private fun builder(channelId: String, @StringRes channelName: Int): NotificationCompat.Builder {
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(channelId, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(context.getString(channelName))
                .build(),
        )
        return NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(ACCENT)
            .setAutoCancel(true)
            .setSilent(isBedtime())
    }

    private fun isBedtime(): Boolean {
        val now = LocalTime.now()
        return isBetween(now.hour * 60 + now.minute, settings.current.bedtimeStartMin, settings.current.bedtimeEndMin)
    }

    private suspend fun image(url: String?, round: Boolean): Bitmap? =
        if (round) loadPicture(context, url, 192, 192, CircleCropTransformation()) else loadPicture(context, url, 720, 405)

    companion object {
        /** Names the notification an intent comes from, for [dismiss]. */
        const val EXTRA_TAG = "notification"

        private const val CHANNEL_NEW_VIDEOS = "new_videos"
        private const val CHANNEL_REMINDERS = "reminders"
        private const val GROUP = "new_videos"
        private const val ACCENT = 0xFFFFB547.toInt()

        private const val NEW_VIDEO = 1
        private const val SUMMARY = 2
        private const val REMINDER = 3
    }
}
