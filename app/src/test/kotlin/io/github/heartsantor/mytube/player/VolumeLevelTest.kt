package io.github.heartsantor.mytube.player

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VolumeLevelTest {
    private val rate = 48_000

    /** Plays a tone and returns how loud its last second comes out. */
    private fun VolumeLevel.play(amplitude: Double, seconds: Int): Double {
        var energy = 0.0
        for (i in 0 until rate * seconds) {
            val out = adjust((sin(2 * PI * 440 * i / rate) * amplitude * Short.MAX_VALUE).toInt().toShort()) / 32768.0
            if (i >= rate * (seconds - 1)) energy += out * out
        }
        return sqrt(energy / rate)
    }

    @Test
    fun `quiet and loud parts come closer together`() {
        val quiet = VolumeLevel(rate, 1).play(amplitude = 0.03, seconds = 20)
        val loud = VolumeLevel(rate, 1).play(amplitude = 0.9, seconds = 20)
        val before = 0.9 / 0.03
        assertTrue("$quiet and $loud", loud / quiet < before / 3)
        assertTrue("$quiet and $loud", loud > quiet)
    }

    @Test
    fun `ordinary speech stays as it is`() {
        val level = VolumeLevel(rate, 1).play(amplitude = 0.178, seconds = 10)
        assertEquals(0.126, level, 0.01)
    }

    @Test
    fun `silence is not turned into noise`() {
        val volume = VolumeLevel(rate, 1)
        volume.play(amplitude = 0.178, seconds = 5)
        assertTrue(volume.play(amplitude = 0.002, seconds = 20) < 0.003)
    }

    @Test
    fun `a sudden bang after a quiet part does not overflow`() {
        val volume = VolumeLevel(rate, 2)
        repeat(rate * 20) { volume.adjust(300) }
        var last = 0
        repeat(rate / 10) {
            val sample = if (it / 50 % 2 == 0) Short.MAX_VALUE else Short.MIN_VALUE
            val out = volume.adjust(sample).toInt()
            assertTrue("$sample became $out", if (sample > 0) out > 0 else out < 0)
            last = out
        }
        assertTrue(abs(last) <= Short.MAX_VALUE + 1)
    }
}
