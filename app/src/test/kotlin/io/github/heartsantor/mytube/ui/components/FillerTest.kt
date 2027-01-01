package io.github.heartsantor.mytube.ui.components

import io.github.heartsantor.mytube.ui.PagedState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FillerTest {
    private val filler = Filler()
    private val ready = PagedState<String>(loading = false, hasMore = true)

    /** Every page brings [perPage] items that the filter lets through. Returns how many pages were loaded. */
    private fun fill(shown: Int, perPage: Int, state: PagedState<String> = ready): Int {
        var pages = 0
        var now = shown
        do {
            val before = pages
            filler.fill(state, now) { pages++ }
            now += perPage
        } while (pages > before)
        return pages
    }

    @Test
    fun `loads until the screen is full`() {
        assertEquals(0, fill(shown = 10, perPage = 4))
        assertEquals(2, fill(shown = 2, perPage = 4))
        assertFalse(filler.isLoading(ready, 10))
    }

    @Test
    fun `stops after a few pages that bring nothing`() {
        assertEquals(5, fill(shown = 0, perPage = 0))
        assertTrue(filler.isPaused(ready, 0))
        // At the end of a list that did not grow there is nothing new to start from.
        filler.endReached(0)
        assertEquals(0, fill(shown = 0, perPage = 0))
        filler.goOn()
        assertEquals(5, fill(shown = 0, perPage = 0))
    }

    @Test
    fun `goes on when somebody scrolls to the end`() {
        filler.endReached(12)
        assertTrue(filler.isLoading(ready, 12))
        assertEquals(1, fill(shown = 12, perPage = 20))
    }

    @Test
    fun `leaves a list alone that is loading, has failed or is complete`() {
        assertEquals(0, fill(0, 0, ready.copy(loading = true)))
        assertEquals(0, fill(0, 0, ready.copy(error = Exception())))
        assertEquals(0, fill(0, 0, ready.copy(hasMore = false)))
        assertFalse(filler.isPaused(ready.copy(hasMore = false), 0))
    }
}
