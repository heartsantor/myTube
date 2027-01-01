package io.github.heartsantor.mytube

import io.github.heartsantor.mytube.ui.player.screenRateFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScreenRateTest {
    private val television = listOf(23.976f, 24f, 25f, 29.97f, 30f, 50f, 59.94f, 60f)

    @Test
    fun `films get a screen with 24 pictures`() {
        assertEquals(24f, screenRateFor(24f, television))
        assertEquals(24f, screenRateFor(23.976f, television))
    }

    @Test
    fun `a whole multiple is as good and keeps the menus smooth`() {
        assertEquals(60f, screenRateFor(30f, television))
        assertEquals(50f, screenRateFor(25f, television))
        assertEquals(120f, screenRateFor(24f, television + 120f))
    }

    @Test
    fun `nothing changes when no rate fits`() {
        assertNull(screenRateFor(24f, listOf(60f)))
        assertNull(screenRateFor(50f, listOf(24f, 60f)))
        assertNull(screenRateFor(0f, television))
    }
}
