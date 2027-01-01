package io.github.heartsantor.mytube.player

import io.github.heartsantor.mytube.data.remote.SkipSegment
import io.github.heartsantor.mytube.data.remote.VideoMarks
import io.github.heartsantor.mytube.data.settings.SegmentCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackStateTest {
    private val queue = PlayQueue(listOf(video("a"), video("b")), index = 1)

    @Test
    fun `the next video keeps what was chosen for the session`() {
        val chosen = PlaybackState(
            video = video("a"),
            speed = 1.5f,
            muted = true,
            repeatMode = RepeatMode.ALL,
            sleepAtMs = 5,
            audioOnly = true,
        )
        assertEquals(chosen.copy(video = video("b"), queue = queue.videos, queueIndex = 1), chosen.startingWith(queue))
    }

    @Test
    fun `after the last video of a queue comes the first one only when it repeats`() {
        val last = PlaybackState().with(queue)
        assertFalse(last.hasNext)
        assertTrue(last.copy(queueIndex = 0).hasNext)
        assertTrue(last.copy(repeatMode = RepeatMode.ALL).hasNext)
        assertFalse(PlaybackState().with(queue.clear()).copy(repeatMode = RepeatMode.ALL).hasNext)
    }

    @Test
    fun `a queue comes back from the state as it was`() {
        val made = queue.copy(byHand = true)
        assertEquals(made, PlaybackState().with(made).playQueue)
        assertEquals(made, PlaybackState().startingWith(made).playQueue)
    }

    @Test
    fun `the next video starts without anything of the last one`() {
        val old = PlaybackState(
            video = video("a"),
            pageFailed = true,
            error = PlaybackError.NETWORK,
            skipAtMs = 1,
            ended = true,
            upNext = UpNext(video("b"), startsAtMs = 1),
            stillWatching = true,
            tracks = TrackOptions(qualityMode = QualityMode.HIGH),
            loop = LoopRange(1, 2),
            marks = VideoMarks(listOf(SkipSegment("s", SegmentCategory.SPONSOR, 1, 2)), highlightMs = 1),
        )
        assertEquals(PlaybackState(video = video("b"), queue = queue.videos, queueIndex = 1), old.startingWith(queue))
    }
}
