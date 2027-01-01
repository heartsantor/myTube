package io.github.heartsantor.mytube.data.local

import io.github.heartsantor.mytube.model.Video
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is left of two answers about the same video. */
class VideoDetailsTest {
    private val hour = 60 * 60_000L
    private val now = 1_000_000 * hour
    private val full = Video(
        "a", "Title", "UC1", "Blender", "avatar", "thumbnail", durationSec = 60, views = 500, publishedAt = now - 50 * hour,
    )

    private fun after(old: Video, new: Video) = new.toEntity().completedBy(old.toEntity(), now)

    @Test
    fun `nothing that is known gets lost`() {
        val short = Video("a", "New title", thumbnail = "upright", isShort = true)
        assertEquals(
            full.copy(title = "New title", thumbnail = "upright", isShort = true).toEntity(),
            after(full, short),
        )
        // And what is new counts.
        val newer = full.copy(views = 900, channelName = "Blender Studio", durationSec = 61)
        assertEquals(newer.toEntity(), after(full, newer))
    }

    @Test
    fun `a rounded date does not replace an exact one`() {
        val rounded = full.copy(publishedText = "2 days ago", publishedAt = now - 48 * hour)
        assertEquals(full.publishedAt, after(full, rounded).publishedAt)
        assertNull(after(full, rounded).publishedText)
        assertEquals(full.publishedAt, after(rounded, full).publishedAt)
        // Of two rounded ones the first is closer.
        val later = full.copy(publishedText = "1 year ago", publishedAt = now - 365 * 24 * hour)
        assertEquals("2 days ago", after(rounded, later).publishedText)
    }

    @Test
    fun `a planned video can be moved, and counts from its start`() {
        val planned = full.copy(publishedAt = now + 5 * hour, durationSec = 0)
        assertEquals(now + 9 * hour, after(planned, planned.copy(publishedAt = now + 9 * hour)).publishedAt)
        // Running streams have no date. This one has begun early.
        assertNull(after(planned, planned.copy(publishedAt = null, isLive = true)).publishedAt)
        // The feed of the channel only knows when it was announced.
        val started = full.copy(publishedAt = now - hour)
        assertEquals(now - hour, after(started, full.copy(publishedAt = now - 90 * hour)).publishedAt)
    }

    @Test
    fun `people who watch a stream are not its views`() {
        val live = full.copy(isLive = true, views = 40)
        val ended = after(live, full.copy(isLive = false, views = -1))
        assertEquals(-1L, ended.views)
        assertEquals(40L, after(live, live.copy(views = -1)).views)
    }

    @Test
    fun `a duration that nobody knows is not asked for again`() {
        val asked = full.toEntity().copy(durationSec = -1)
        assertEquals(-1L, full.copy(durationSec = 0).toEntity().completedBy(asked, now).durationSec)
        assertEquals(60L, full.toEntity().completedBy(asked, now).durationSec)
        assertEquals(0L, asked.toModel().durationSec)
    }

    @Test
    fun `an unfinished entry keeps what it has`() {
        val empty = Video("a", "")
        assertTrue(after(full, empty).run { title == "Title" && channelId == "UC1" && channelAvatar == "avatar" && thumbnail == "thumbnail" })
    }
}
