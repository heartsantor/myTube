package io.github.heartsantor.mytube.player

import java.util.concurrent.TimeUnit
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StillWatchingTest {
    private var now = 1_000L
    private val question = StillWatching { now }

    private fun pass(minutes: Long) {
        now += TimeUnit.MINUTES.toMillis(minutes)
    }

    @Test
    fun `asks after four hours, and earlier on mobile data`() {
        pass(29)
        assertFalse(question.isDue(costly = true))
        pass(1)
        assertTrue(question.isDue(costly = true))
        assertFalse(question.isDue(costly = false))
        pass(210)
        assertTrue(question.isDue(costly = false))
    }

    @Test
    fun `every touch starts the time again`() {
        pass(239)
        question.userIsActive()
        pass(239)
        assertFalse(question.isDue(costly = false))
        pass(1)
        assertTrue(question.isDue(costly = false))
    }
}
