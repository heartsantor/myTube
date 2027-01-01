package io.github.heartsantor.mytube.ui.shorts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortsLayoutTest {
    @Test
    fun `fills the page of a phone and knows what is cut off`() {
        val layout = shortsLayout(360f, 700f, USUAL_SHAPE)
        assertTrue(layout.fills)
        assertFalse(layout.beside)
        assertEquals(360f, layout.width)
        assertEquals((700 * USUAL_SHAPE - 360) / 2, layout.cutX)
        assertEquals(0f, layout.cutY)
    }

    @Test
    fun `cuts top and bottom on a page that is a little wider`() {
        val layout = shortsLayout(400f, 660f, USUAL_SHAPE)
        assertTrue(layout.fills)
        assertEquals(0f, layout.cutX)
        assertEquals((400 / USUAL_SHAPE - 660) / 2, layout.cutY)
    }

    @Test
    fun `shows a square or wide video as a whole`() {
        for (shape in listOf(1f, 16f / 9)) {
            val layout = shortsLayout(360f, 700f, shape)
            assertFalse(layout.fills)
            assertEquals(0f, layout.cutX)
            assertEquals(0f, layout.cutY)
        }
    }

    @Test
    fun `puts texts beside the picture on tablets and televisions`() {
        val layout = shortsLayout(960f, 520f, USUAL_SHAPE)
        assertTrue(layout.beside)
        assertEquals(520f, layout.height, 0.01f)
        assertEquals(USUAL_SHAPE, layout.width / layout.height, 0.001f)
        assertEquals(960f, layout.width + 2 * layout.side, 0.01f)
    }

    @Test
    fun `keeps room for the texts when a video is wide`() {
        val layout = shortsLayout(960f, 520f, 16f / 9)
        assertTrue(layout.beside)
        assertEquals(200f, layout.side, 0.01f)
        assertEquals(16f / 9, layout.width / layout.height, 0.001f)
    }

    @Test
    fun `a tablet held upright has no room beside the picture`() = assertFalse(shortsLayout(800f, 1200f, USUAL_SHAPE).beside)
}
