package io.github.heartsantor.mytube.player

import androidx.media3.exoplayer.ExoPlayer
import java.lang.reflect.Proxy
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeekingTest {
    private var position = 50_000L
    private var loadedUntil = 90_000L
    private val player = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(ExoPlayer::class.java)) { _, method, args ->
        when (method.name) {
            "getCurrentPosition" -> position
            "getBufferedPosition" -> loadedUntil
            "getDuration" -> 200_000L
            "seekTo" -> {
                position = args[0] as Long
                null
            }
            else -> null
        }
    } as ExoPlayer
    private val state = MutableStateFlow(PlaybackState(video = video("a")))
    private val seeking = Seeking(player, state)

    @Test
    fun `dragging shows what has been loaded and downloads nothing`() {
        seeking.scrub(80_000)
        assertEquals(80_000, position)
        seeking.scrub(120_000)
        seeking.scrub(10_000)
        assertEquals(80_000, position)
        seeking.finishScrub(120_000)
        assertEquals(120_000, position)
        assertFalse(seeking.isScrubbing)
    }

    @Test
    fun `dragging to the end does not end the video before the finger is lifted`() {
        loadedUntil = 200_000
        seeking.scrub(199_000)
        seeking.scrub(200_000)
        assertEquals(199_000, position)
        assertTrue(seeking.isScrubbing)
        seeking.finishScrub(200_000)
        assertEquals(200_000, position)
    }

    @Test
    fun `cancelling goes back to where it began`() {
        seeking.scrub(60_000)
        seeking.scrub(70_000)
        seeking.cancelScrub()
        assertEquals(50_000, position)
        // Without a finger on the bar there is nothing to cancel.
        position = 65_000
        seeking.cancelScrub()
        assertEquals(65_000, position)
    }

    @Test
    fun `a drag ends with its video`() {
        seeking.scrub(60_000)
        // The next video has begun under the finger.
        seeking.stopScrubbing()
        position = 1_000
        seeking.finishScrub(120_000)
        seeking.cancelScrub()
        assertEquals(1_000, position)
    }

    @Test
    fun `a loop jumps back before the video is over`() {
        seeking.setLoop(100_000, 200_000)
        assertEquals(LoopRange(100_000, 199_700), state.value.loop)
        assertEquals(100_000, position)
        assertEquals(199_700L, seeking.checkLoop(150_000))
        assertEquals(100_000, position)
        position = 199_750
        seeking.checkLoop(position)
        assertEquals(100_000, position)
    }

    @Test
    fun `a loop that is too short is ignored`() {
        seeking.setLoop(100_000, 100_500)
        assertNull(state.value.loop)
        assertNull(seeking.checkLoop(100_000))
    }
}
