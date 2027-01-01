package io.github.heartsantor.mytube.ui.player

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PictureZoomTest {
    private val screen = Size(2000f, 1000f)

    @Test
    fun `what is between the fingers stays there`() {
        val zoom = PictureZoom()
        val at = Offset(300f, -100f)
        zoom.pinch(2f, at, Offset.Zero, screen)
        assertEquals(2f, zoom.scale)
        // The same point of the picture: its place from the middle, twice as large and moved.
        assertEquals(at, at * zoom.scale + zoom.offset)
    }

    @Test
    fun `the edge never comes into the screen`() {
        val zoom = PictureZoom()
        zoom.pinch(3f, Offset.Zero, Offset.Zero, screen)
        zoom.move(Offset(9000f, -9000f), screen)
        assertEquals(Offset(2000f, -1000f), zoom.offset)
        zoom.pinch(0.5f, Offset.Zero, Offset.Zero, screen)
        assertEquals(Offset(500f, -250f), zoom.offset)
        zoom.pinch(0.1f, Offset.Zero, Offset(50f, 50f), screen)
        assertEquals(0f, zoom.offset.getDistance())
        zoom.reset()
        assertFalse(zoom.isOn)
    }

    @Test
    fun `it grows to eight times at most`() {
        val zoom = PictureZoom()
        repeat(10) { zoom.pinch(2f, Offset.Zero, Offset.Zero, screen) }
        assertEquals(8f, zoom.scale)
    }

    @Test
    fun `a pinch first fills the screen and then goes on`() {
        assertEquals(Pinched.NOTHING, pinched(1.05f, filling = 1.25f, fills = false))
        assertEquals(Pinched.FILL, pinched(1.3f, filling = 1.25f, fills = false))
        assertEquals(Pinched.FREE, pinched(1.6f, filling = 1.25f, fills = false))
        assertEquals(Pinched.FREE, pinched(1.3f, filling = 1.25f, fills = true))
        assertEquals(Pinched.FIT, pinched(0.85f, filling = 1.25f, fills = true))
    }
}
