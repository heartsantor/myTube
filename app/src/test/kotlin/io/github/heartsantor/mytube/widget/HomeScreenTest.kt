package io.github.heartsantor.mytube.widget

import io.github.heartsantor.mytube.data.WatchedVideo
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.VideoProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeScreenTest {
    @Test
    fun `shows as many videos as fit`() {
        assertEquals(listOf(1, 1, 2, 3, 5), listOf(60, 120, 180, 250, 900).map(WidgetRows::fitting))
        assertFalse(WidgetRows.hasTitle(80))
        assertTrue(WidgetRows.hasTitle(120))
        assertEquals("the home screen does not tell", 2, WidgetRows.fitting(0))
    }

    @Test
    fun `is only drawn again when something can be seen`() {
        fun row(seconds: Long) = listOf(WatchedVideo(Video("a", "A"), VideoProgress(seconds * 1000, 1_000_000), seconds))
        assertEquals(whatIsSeen(row(110)), whatIsSeen(row(120)))
        assertNotEquals(whatIsSeen(row(110)), whatIsSeen(row(170)))
        assertNotEquals("locked is not empty", whatIsSeen(null), whatIsSeen(emptyList()))
    }
}
