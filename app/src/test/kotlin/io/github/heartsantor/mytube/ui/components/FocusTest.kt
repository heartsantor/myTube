package io.github.heartsantor.mytube.ui.components

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Test

/** Where a remote goes on when the card or button it was on is gone. */
class FocusTest {
    private fun card(x: Int, y: Int) = Rect(x * 260f, y * 200f, x * 260f + 250f, y * 200f + 190f)

    private fun next(from: Rect, vararg places: Rect) = places.toList().sortedWith(nearestTo(from)).first()

    @Test
    fun `the card that has moved up takes the place of a removed one`() =
        assertEquals(card(2, 1), next(from = card(2, 1), card(1, 1), card(2, 0), card(2, 1), card(0, 0)))

    @Test
    fun `after the last card of a row it is the one before`() =
        assertEquals(card(2, 1), next(from = card(3, 1), card(0, 1), card(1, 1), card(2, 1), card(3, 3), card(0, 2)))

    @Test
    fun `a long row that touches the old place wins over a short one further away`() {
        val long = Rect(0f, 100f, 2000f, 160f)
        assertEquals(long, next(from = Rect(0f, 40f, 300f, 100f), Rect(320f, 40f, 400f, 100f), long))
    }

    @Test
    fun `a new page starts at the top left`() {
        val barButton = Rect(1700f, 20f, 1750f, 70f)
        assertEquals(card(0, 1), next(from = Rect.Zero, barButton, card(1, 1), card(0, 1), card(0, 2)))
    }
}
