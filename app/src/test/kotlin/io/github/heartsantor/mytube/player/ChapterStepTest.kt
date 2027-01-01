package io.github.heartsantor.mytube.player

import io.github.heartsantor.mytube.model.Chapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChapterStepTest {
    private val chapters = listOf("One", "Two", "Three").mapIndexed { i, title -> Chapter(title, i * 60_000L, thumbnail = null) }

    private fun step(positionMs: Long, forward: Boolean) = chapterStep(positionMs, chapters, forward)?.title

    @Test
    fun `goes on to the next chapter until there is none`() {
        assertEquals("Two", step(0, forward = true))
        assertEquals("Three", step(60_000, forward = true))
        assertNull(step(120_000, forward = true))
    }

    @Test
    fun `goes back to the start of the chapter first, and then to the one before`() {
        assertEquals("Two", step(90_000, forward = false))
        assertEquals("One", step(61_000, forward = false))
        assertEquals("One", step(1_000, forward = false))
    }

    @Test
    fun `without chapters nothing happens`() {
        assertNull(chapterStep(5_000, emptyList(), forward = true))
        assertNull(chapterStep(5_000, emptyList(), forward = false))
    }
}
