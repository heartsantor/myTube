package io.github.heartsantor.mytube.notify

import io.github.heartsantor.mytube.data.local.SubscriptionEntity
import io.github.heartsantor.mytube.model.Video
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json

/** New videos of one channel, the newest first. */
data class ChannelNews(val channel: SubscriptionEntity, val videos: List<Video>)

/** More notifications at once than this nobody reads, so one that sums them up takes their place. */
const val MAX_NOTIFICATIONS = 5

private val NEWS_AGE_MS = TimeUnit.DAYS.toMillis(3)
private val CHECK_AGE_MS = TimeUnit.MINUTES.toMillis(30)

/**
 * Whether a video the app has not seen before is new to the user as well. At the first check of a channel
 * everything is new to the app, and after a long pause there are uploads nobody calls news any more.
 */
fun isNews(video: Video, channel: SubscriptionEntity, firstCheck: Boolean, now: Long): Boolean {
    // Running streams come without a date.
    val published = video.publishedAt ?: return video.isLive && !firstCheck
    return published > maxOf(channel.subscribedAt, now - NEWS_AGE_MS)
}

/** The channel with the latest upload comes first. */
fun groupNews(found: Map<SubscriptionEntity, List<Video>>): List<ChannelNews> =
    found.filterValues { it.isNotEmpty() }
        .map { (channel, videos) -> ChannelNews(channel, videos.sortedByDescending(Video::newsTime)) }
        .sortedByDescending { it.videos.first().newsTime }

/** Streams without a date are running now. */
private val Video.newsTime get() = publishedAt ?: Long.MAX_VALUE

/** The stored feed is good enough for half an hour, unless it lacks a channel somebody has just subscribed to. */
fun isCheckDue(channels: List<SubscriptionEntity>, checkedAt: Long, now: Long): Boolean =
    channels.isNotEmpty() && (now - checkedAt !in 0..CHECK_AGE_MS || channels.any { it.subscribedAt in checkedAt + 1..now })

private val json = Json { ignoreUnknownKeys = true }

/** For a video that Android keeps for us. An update of the app may come before it is read again. */
fun Video.toJson(): String = json.encodeToString(this)
fun videoFromJson(text: String): Video = json.decodeFromString(text)

/** The choice of hours between two checks that also has a time of day. */
const val ONCE_A_DAY = 24

/** When the clock next shows [minute], counted from midnight. */
fun nextTime(minute: Int, now: ZonedDateTime): ZonedDateTime {
    val time = LocalTime.MIDNIGHT.plusMinutes(minute.toLong())
    return now.with(time).takeIf { it > now } ?: now.toLocalDate().plusDays(1).atTime(time).atZone(now.zone)
}

/** Whether a minute of the day lies in a time span that may reach over midnight. */
fun isBetween(minute: Int, start: Int?, end: Int?): Boolean = when {
    start == null || end == null -> false
    start <= end -> minute in start..<end
    else -> minute >= start || minute < end
}
