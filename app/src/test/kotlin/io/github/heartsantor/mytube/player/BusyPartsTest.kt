package io.github.heartsantor.mytube.player

import io.github.heartsantor.mytube.data.remote.HeatPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BusyPartsTest {
    /** One point for every 10 seconds. */
    private fun heat(vararg scores: Double) = scores.mapIndexed { i, score -> HeatPoint(i * 10_000L, 10_000, score.toFloat()) }

    @Test
    fun `a part begins halfway up its hill`() {
        assertEquals(listOf(50_000L), busyParts(heat(1.0, 0.5, 0.2, 0.2, 0.3, 0.6, 0.9, 0.5, 0.3)))
    }

    @Test
    fun `small steps belong to the hill around them`() {
        assertEquals(listOf(40_000L), busyParts(heat(0.2, 0.3, 0.35, 0.3, 0.6, 0.55, 0.9, 0.2)))
    }

    @Test
    fun `every hill counts, also one at the very end`() {
        assertEquals(listOf(20_000L, 60_000L), busyParts(heat(0.1, 0.1, 0.8, 0.3, 0.1, 0.1, 0.6)))
    }

    @Test
    fun `a start that everybody sees, a flat curve and low waves are nothing to jump to`() {
        assertEquals(emptyList<Long>(), busyParts(heat(1.0, 0.8, 0.5, 0.4, 0.3)))
        assertEquals(emptyList<Long>(), busyParts(heat(0.5, 0.5, 0.5)))
        assertEquals(emptyList<Long>(), busyParts(heat(0.02, 0.3, 0.02, 0.3)))
        assertEquals(emptyList<Long>(), busyParts(emptyList()))
    }

    @Test
    fun `only a part that is clearly ahead is offered`() {
        val heat = heat(0.1, 0.1, 0.8, 0.3, 0.1, 0.1, 0.6, 0.1)
        assertEquals(20_000L, nextBusyPart(5_000, heat))
        assertEquals(60_000L, nextBusyPart(5_001, heat))
        assertNull(nextBusyPart(50_000, heat))
        assertNull(nextBusyPart(0, emptyList()))
    }
}
