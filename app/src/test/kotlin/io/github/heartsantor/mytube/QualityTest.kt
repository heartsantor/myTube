package io.github.heartsantor.mytube

import io.github.heartsantor.mytube.player.qualityLines
import org.junit.Assert.assertEquals
import org.junit.Test

class QualityTest {
    @Test
    fun `sizes get the name people know`() {
        assertEquals(1080, qualityLines(1920, 1080))
        assertEquals(1080, qualityLines(1920, 804))
        assertEquals(480, qualityLines(854, 450))
        assertEquals(480, qualityLines(640, 480))
        assertEquals(240, qualityLines(426, 240))
        assertEquals(1080, qualityLines(1080, 1920))
        assertEquals(2160, qualityLines(3840, 2160))
    }

    @Test
    fun `an unusual size keeps its own number`() {
        assertEquals(608, qualityLines(608, 1080))
    }
}
