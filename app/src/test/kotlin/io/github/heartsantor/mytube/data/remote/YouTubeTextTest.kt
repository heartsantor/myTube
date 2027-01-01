package io.github.heartsantor.mytube.data.remote

import io.github.heartsantor.mytube.data.remote.Samples.DAY
import io.github.heartsantor.mytube.data.remote.Samples.at
import io.github.heartsantor.mytube.data.remote.Samples.now
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeTextTest {
    @Test
    fun `counts with and without units`() {
        val counts = mapOf(
            "1,219 views" to 1_219L,
            "8,603,361 views" to 8_603_361L,
            "4.2k watching" to 4_200L,
            "4.1m views" to 4_100_000L,
            "21.5m subscribers" to 21_500_000L,
            "1.3 billion views" to 1_300_000_000L,
            "3bn" to 3_000_000_000L,
            "669k" to 669_000L,
            "1 video" to 1L,
            "75 videos" to 75L,
            "No views" to 0L,
            "3 members" to 3L,
            "Playlist" to -1L,
            "" to -1L,
        )
        assertEquals(counts, counts.mapValues { YouTubeText.count(it.key) })
        assertEquals(-1L, YouTubeText.count(null))
    }

    @Test
    fun `ages in long and short form`() {
        val ages = mapOf(
            "8 days ago" to 8 * DAY,
            "18 hr ago" to 18 * 60 * 60_000L,
            "5 min ago" to 5 * 60_000L,
            "2 mo ago" to 60 * DAY,
            "4 wk ago" to 28 * DAY,
            "Streamed 3 years ago" to 3 * 365 * DAY,
            "1 day ago (edited)" to DAY,
            "Updated yesterday" to DAY,
            "Updated today" to 0L,
        )
        assertEquals(ages, ages.mapValues { now - YouTubeText.date(it.key, now)!! })
    }

    @Test
    fun `exact dates`() {
        assertEquals(at("2027-01-02T15:30:00Z"), YouTubeText.date("Premieres 02/01/2027, 15:30", now))
        assertEquals(at("2026-12-23T12:00:00Z"), YouTubeText.date("Last updated on 23 Dec 2026", now))
        assertEquals(at("2008-09-05T12:00:00Z"), YouTubeText.date("Joined 5 Sept 2008", now))
    }

    @Test
    fun `other texts are not dates`() {
        val texts = listOf("USA Today", "4.2m views", "31/31/2027, 10:00", "Joined 40 Dec 2026", "99999999999999999999 days ago", "")
        texts.forEach { assertNull(it, YouTubeText.date(it, now)) }
        assertNull(YouTubeText.date(null, now))
    }

    @Test
    fun durations() {
        assertEquals(467L, YouTubeText.duration("7:47"))
        assertEquals(42_162L, YouTubeText.duration("11:42:42"))
        assertEquals(9L, YouTubeText.duration(" 0:09 "))
        listOf("LIVE", "Shorts", "75 videos", "7:4", null).forEach { assertNull(it, YouTubeText.duration(it)) }
    }
}
