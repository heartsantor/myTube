package io.github.heartsantor.mytube.notify

import io.github.heartsantor.mytube.data.local.Bell
import io.github.heartsantor.mytube.data.local.SubscriptionEntity
import io.github.heartsantor.mytube.model.Video
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit.DAYS
import java.util.concurrent.TimeUnit.HOURS
import java.util.concurrent.TimeUnit.MINUTES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsTest {
    private val now = 1_800_000_000_000

    private fun channel(id: String = "a", subscribedAt: Long = now - DAYS.toMillis(100)) = SubscriptionEntity(id, id, null, subscribedAt)
    private fun video(id: String, publishedAt: Long?, isLive: Boolean = false) = Video(id, id, publishedAt = publishedAt, isLive = isLive)

    @Test
    fun `an upload of the last hours is news`() =
        assertTrue(isNews(video("v", now - HOURS.toMillis(2)), channel(), firstCheck = false, now))

    @Test
    fun `what was there before the subscription is not news`() {
        val subscribed = channel(subscribedAt = now - MINUTES.toMillis(5))
        assertFalse(isNews(video("v", now - HOURS.toMillis(2)), subscribed, firstCheck = true, now))
        assertTrue(isNews(video("v", now - MINUTES.toMillis(1)), subscribed, firstCheck = true, now))
    }

    @Test
    fun `old uploads are not news, even if the app did not know them`() =
        assertFalse(isNews(video("v", now - DAYS.toMillis(20)), channel(), firstCheck = false, now))

    @Test
    fun `a running stream is news, but not at the first check`() {
        val stream = video("v", publishedAt = null, isLive = true)
        assertTrue(isNews(stream, channel(), firstCheck = false, now))
        assertFalse(isNews(stream, channel(), firstCheck = true, now))
    }

    @Test
    fun `a video without a date cannot be called new`() =
        assertFalse(isNews(video("v", publishedAt = null), channel(), firstCheck = false, now))

    @Test
    fun `news are grouped by channel, the latest first`() {
        val news = groupNews(
            mapOf(
                channel("a") to listOf(video("a1", now - 30), video("a2", now - 20)),
                channel("b") to emptyList(),
                channel("c") to listOf(video("c1", now - 10)),
            ),
        )
        assertEquals(listOf("c", "a"), news.map { it.channel.channelId })
        assertEquals(listOf("a2", "a1"), news[1].videos.map { it.id })
    }

    @Test
    fun `a running stream comes before everything else`() {
        val news = groupNews(
            mapOf(
                channel("a") to listOf(video("a1", now - 10)),
                channel("b") to listOf(video("b1", now - 20), video("b2", publishedAt = null, isLive = true)),
            ),
        )
        assertEquals(listOf("b2", "b1"), news.first().videos.map { it.id })
    }

    @Test
    fun `checks again after half an hour`() {
        val channels = listOf(channel())
        assertFalse(isCheckDue(channels, now - MINUTES.toMillis(29), now))
        assertTrue(isCheckDue(channels, now - MINUTES.toMillis(31), now))
        assertTrue(isCheckDue(channels, checkedAt = 0, now))
        assertFalse(isCheckDue(emptyList(), checkedAt = 0, now))
    }

    @Test
    fun `checks at once when a channel is new or the clock was set back`() {
        assertTrue(isCheckDue(listOf(channel(), channel("b", subscribedAt = now - 10)), now - 20, now))
        assertTrue(isCheckDue(listOf(channel()), now + DAYS.toMillis(1), now))
    }

    @Test
    fun `a subscription from the future does not ask for a check each time`() =
        assertFalse(isCheckDue(listOf(channel(subscribedAt = now + DAYS.toMillis(1))), now - MINUTES.toMillis(1), now))

    @Test
    fun `a stored video can be read again, also with something in it this version does not know`() {
        val video = Video("v", "A \"title\"", channelId = "a", publishedAt = now)
        assertEquals(video, videoFromJson(video.toJson()))
        assertEquals(Video("v", "Title"), videoFromJson("""{"id":"v","title":"Title","rating":5}"""))
    }

    @Test
    fun `bedtime may reach over midnight`() {
        assertTrue(isBetween(23 * 60, 22 * 60, 7 * 60))
        assertTrue(isBetween(6 * 60, 22 * 60, 7 * 60))
        assertFalse(isBetween(7 * 60, 22 * 60, 7 * 60))
        assertTrue(isBetween(13 * 60, 12 * 60, 14 * 60))
        assertFalse(isBetween(15 * 60, 12 * 60, 14 * 60))
        assertFalse(isBetween(0, null, null))
    }

    @Test
    fun `the daily check comes when the clock next shows its time`() {
        val noon = ZonedDateTime.of(2026, 3, 28, 12, 0, 0, 0, ZoneId.of("Europe/Berlin"))
        assertEquals(noon.withHour(18), nextTime(18 * 60, noon))
        assertEquals(noon.plusDays(1).withHour(7).withMinute(30), nextTime(7 * 60 + 30, noon))
        assertEquals("not at once again", noon.plusDays(1), nextTime(12 * 60, noon))
        // The night to the 29th is an hour shorter.
        assertEquals(23, Duration.between(noon, nextTime(12 * 60, noon)).toHours())
    }

    @Test
    fun `a bell can leave out Shorts`() {
        val video = video("v", now)
        val rings = { bell: Bell, isShort: Boolean -> channel().copy(bell = bell).ringsFor(video.copy(isShort = isShort)) }
        assertEquals(listOf(true, true), listOf(rings(Bell.ALL, false), rings(Bell.ALL, true)))
        assertEquals(listOf(true, false), listOf(rings(Bell.LONG, false), rings(Bell.LONG, true)))
        assertEquals(listOf(false, false), listOf(rings(Bell.OFF, false), rings(Bell.OFF, true)))
    }

    @Test
    fun `a reminder comes five minutes early, or at once when it is late`() {
        assertEquals(MINUTES.toMillis(55), reminderDelay(now + HOURS.toMillis(1), now))
        assertEquals(0, reminderDelay(now + MINUTES.toMillis(2), now))
    }

    @Test
    fun `hours after the start a reminder is of no use`() {
        assertFalse(isReminderLate(now + MINUTES.toMillis(5), now))
        assertFalse(isReminderLate(now - HOURS.toMillis(1), now))
        assertTrue(isReminderLate(now - HOURS.toMillis(12), now))
    }
}
