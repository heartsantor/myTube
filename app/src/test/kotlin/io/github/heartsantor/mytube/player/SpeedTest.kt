package io.github.heartsantor.mytube.player

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeedTest {
    @Test
    fun `speed moves in steps within its range`() {
        assertEquals(1f, roundSpeed(1f))
        assertEquals(1.05f, roundSpeed(1.0499999f))
        assertEquals(1.75f, roundSpeed(1.76f))
        assertEquals(0.25f, roundSpeed(0.1f))
        assertEquals(4f, roundSpeed(5f))
    }

    @Test
    fun `twelve half tones are an octave`() {
        assertEquals(1f, pitchFactor(0))
        assertEquals(2f, pitchFactor(12), 0.0001f)
        assertEquals(0.5f, pitchFactor(-12), 0.0001f)
        assertEquals(1.0595f, pitchFactor(1), 0.0001f)
    }
}
