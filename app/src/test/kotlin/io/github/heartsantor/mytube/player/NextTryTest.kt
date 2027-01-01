package io.github.heartsantor.mytube.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NextTryTest {
    private val start = 1_000_000_000L
    private val minute = 60_000L

    @Test
    fun `a planned video is tried when it starts, every minute while it is late, and then no more`() {
        assertEquals(start + 10_000, nextTry(start, now = start - 300 * minute))
        assertEquals(start + 10_000, nextTry(start, now = start - 1))
        assertEquals(start + 6 * minute, nextTry(start, now = start + 5 * minute))
        assertNull(nextTry(start, now = start + 30 * minute))
    }
}
