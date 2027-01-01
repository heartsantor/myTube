package io.github.heartsantor.mytube.player

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SleepTimerTest {
    private val state = MutableStateFlow(PlaybackState())
    private var volume = 1f
    private var asleep = false
    private var clockAhead = 0L
    private var waits = false
    private var waiting = false

    private fun TestScope.timer() =
        SleepTimer(backgroundScope, state, { currentTime + clockAhead }, { volume = it }, { waits }, { waiting = true }) { asleep = true }

    @Test
    fun `gets quiet before it ends playback`() = runTest {
        timer().start(10)
        assertEquals(600_000L, state.value.sleepAtMs)
        advanceTimeBy(589_000)
        assertEquals(1f, volume)
        advanceTimeBy(6_100)
        assertEquals(0.5f, volume, 0.03f)
        assertFalse(asleep)
        advanceTimeBy(5_000)
        assertTrue(asleep)
        assertEquals(1f, volume)
        assertNull(state.value.sleepAtMs)
    }

    @Test
    fun `more time makes it loud again`() = runTest {
        val timer = timer()
        timer.start(1)
        advanceTimeBy(55_000)
        assertTrue(volume < 1f)
        timer.extend(5)
        assertEquals(1f, volume)
        assertEquals(360_000L, state.value.sleepAtMs)
        advanceTimeBy(100_000)
        assertFalse(asleep)
        advanceTimeBy(210_000)
        assertTrue(asleep)
    }

    @Test
    fun `may wait for the end of the video`() = runTest {
        waits = true
        timer().start(1)
        advanceTimeBy(59_000)
        assertEquals(1f, volume)
        assertFalse(waiting)
        advanceTimeBy(2_000)
        assertTrue(waiting && state.value.sleepAtEnd)
        assertFalse(asleep)
        assertNull(state.value.sleepAtMs)
    }

    @Test
    fun `can be switched off`() = runTest {
        val timer = timer()
        timer.extend(1)
        assertEquals(60_000L, state.value.sleepAtMs)
        timer.cancel()
        advanceTimeBy(120_000)
        assertFalse(asleep)
    }

    @Test
    fun `the end of the video replaces a time`() = runTest {
        val timer = timer()
        timer.start(1)
        timer.atEndOfVideo()
        assertNull(state.value.sleepAtMs)
        assertTrue(state.value.sleepAtEnd)
        timer.start(1)
        assertFalse(state.value.sleepAtEnd)
    }

    @Test
    fun `a timer that ran out while the device slept is forgotten`() = runTest {
        val timer = timer()
        timer.start(30)
        timer.dropIfOver()
        assertEquals(1_800_000L, state.value.sleepAtMs)
        clockAhead = 8 * 60 * 60_000
        timer.dropIfOver()
        assertNull(state.value.sleepAtMs)
        advanceTimeBy(3_600_000)
        assertFalse(asleep)
    }
}
