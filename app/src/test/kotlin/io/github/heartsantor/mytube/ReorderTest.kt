package io.github.heartsantor.mytube

import io.github.heartsantor.mytube.ui.playlist.RowPlace
import io.github.heartsantor.mytube.ui.playlist.rowToReplace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReorderTest {
    private val above = RowPlace("above", 0, 100)
    private val dragged = RowPlace("dragged", 100, 100)
    private val below = RowPlace("below", 200, 100)
    private val last = RowPlace("last", 300, 200)
    private val others = listOf(above, below, last)

    private fun replacedAt(top: Float) = rowToReplace(dragged, top, others)?.key

    @Test
    fun `stays while it covers less than half of a neighbor`() {
        assertNull(replacedAt(100f))
        assertNull(replacedAt(149f))
        assertNull(replacedAt(51f))
    }

    @Test
    fun `changes places with a neighbor that is half covered`() {
        assertEquals("below", replacedAt(151f))
        assertEquals("above", replacedAt(49f))
    }

    @Test
    fun `a quick move passes several rows`() {
        assertEquals("last", replacedAt(320f))
        assertEquals("above", rowToReplace(last, 20f, listOf(above, dragged, below))?.key)
    }

    @Test
    fun `there is nothing to change places with at the ends`() {
        assertNull(rowToReplace(above, -500f, listOf(dragged, below, last)))
        assertNull(rowToReplace(last, 900f, listOf(above, dragged, below)))
    }
}
