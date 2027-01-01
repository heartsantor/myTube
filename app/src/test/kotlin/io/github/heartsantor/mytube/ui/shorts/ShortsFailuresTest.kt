package io.github.heartsantor.mytube.ui.shorts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortsFailuresTest {
    private val failures = ShortsFailures()

    @Test
    fun `gives up after three in a row`() =
        assertEquals(listOf(true, true, true, false, false), List(5) { failures.maySkip() })

    @Test
    fun `one that plays starts the count again`() {
        repeat(3) { failures.maySkip() }
        failures.plays("a")
        assertTrue(failures.maySkip())
    }

    @Test
    fun `the one on the screen counts only once`() {
        failures.plays("a")
        repeat(3) {
            failures.maySkip()
            failures.plays("a")
        }
        assertFalse(failures.maySkip())
    }
}
