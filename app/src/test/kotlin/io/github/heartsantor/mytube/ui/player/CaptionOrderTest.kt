package io.github.heartsantor.mytube.ui.player

import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import io.github.heartsantor.mytube.player.SubtitleOption
import io.github.heartsantor.mytube.player.TrackOptions
import io.github.heartsantor.mytube.player.saidOnce
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class CaptionOrderTest {
    private val before = Locale.getDefault()

    @After
    fun restore() = Locale.setDefault(before)

    @Test
    fun `likely languages come first`() {
        Locale.setDefault(Locale.forLanguageTag("bn-BD"))
        val tracks = TrackOptions(subtitles = listOf("ar", "bn", "de", "en-GB", "fr").map { SubtitleOption(TrackGroup(Format.Builder().build()), it, it, selected = false) })
        assertEquals(listOf("bn", "en-GB", "ar", "de", "fr"), tracks.subtitlesInOrder(null).map { it.language })
        assertEquals(listOf("fr", "bn", "en-GB", "ar", "de"), tracks.subtitlesInOrder("fr-CA").map { it.language })
    }

    @Test
    fun `names are not repeated`() {
        assertEquals("Deutsch", "Deutsch Deutsch".saidOnce())
        assertEquals("English (auto)", "English (auto)".saidOnce())
        assertEquals("", "".saidOnce())
    }
}
