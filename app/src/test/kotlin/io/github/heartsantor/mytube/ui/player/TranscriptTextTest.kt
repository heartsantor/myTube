package io.github.heartsantor.mytube.ui.player

import io.github.heartsantor.mytube.data.remote.Caption
import io.github.heartsantor.mytube.data.remote.TranscriptCue
import io.github.heartsantor.mytube.data.remote.bestCaption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptTextTest {
    private fun caption(language: String, automatic: Boolean = false) = Caption("https://example.org/$language", language, language, automatic)

    @Test
    fun `the language of the user comes first`() {
        val captions = listOf(caption("en", automatic = true), caption("de"), caption("bn", automatic = true))
        assertEquals("bn", bestCaption(captions, listOf("bn", "en"))?.language)
        assertEquals("de", bestCaption(captions, listOf("fr", "de-AT"))?.language)
    }

    @Test
    fun `people write better than machines`() {
        val captions = listOf(caption("en", automatic = true), caption("en-GB"))
        assertEquals(caption("en-GB"), bestCaption(captions, listOf("en")))
    }

    @Test
    fun `without a language of the user it is the one that is spoken`() {
        val captions = listOf(caption("ar"), caption("ko", automatic = true), caption("ko"))
        assertEquals(caption("ko"), bestCaption(captions, listOf("bn")))
        assertEquals("ar", bestCaption(captions.take(1), listOf("bn"))?.language)
        assertNull(bestCaption(emptyList(), listOf("bn")))
    }

    @Test
    fun `short pieces become lines that can be read`() {
        val cues = List(40) { TranscriptCue(it * 1_500L, "some words here") }
        val lines = transcriptLines(cues)
        assertTrue(lines.size in 6..12)
        assertEquals(0L, lines.first().startMs)
        assertEquals("nothing may get lost", cues.joinToString(" ") { it.text }, lines.joinToString(" ") { it.text })
        assertTrue(lines.zipWithNext().all { (a, b) -> a.startMs < b.startMs })
    }

    @Test
    fun `a line ends with a sentence or a pause`() {
        val lines = transcriptLines(
            listOf(
                TranscriptCue(0, "This is the first sentence of it all."),
                TranscriptCue(2_000, "And"),
                TranscriptCue(3_000, "the second"),
                TranscriptCue(20_000, "After a pause"),
            ),
        )
        assertEquals(listOf("This is the first sentence of it all.", "And the second", "After a pause"), lines.map { it.text })
        assertEquals(emptyList<TranscriptLine>(), transcriptLines(emptyList()))
    }

    @Test
    fun `finds the line of a moment`() {
        val lines = listOf(TranscriptLine(1_000, "a"), TranscriptLine(5_000, "b"), TranscriptLine(9_000, "c"))
        fun at(ms: Long) = lines.indexAt(ms, TranscriptLine::startMs)
        assertEquals(-1, at(0))
        assertEquals(0, at(1_000))
        assertEquals(0, at(4_999))
        assertEquals(1, at(5_000))
        assertEquals(2, at(100_000))
        assertEquals(-1, emptyList<TranscriptLine>().indexAt(5, TranscriptLine::startMs))
    }

    @Test
    fun `of several lines at the same time the last one counts`() {
        val lines = listOf(0L, 5L, 5L, 5L, 5L, 9L).map { TranscriptLine(it, "") }
        assertEquals(4, lines.indexAt(5, TranscriptLine::startMs))
        assertEquals(4, lines.indexAt(8, TranscriptLine::startMs))
        assertEquals(5, lines.indexAt(9, TranscriptLine::startMs))
        assertEquals(2, List(3) { TranscriptLine(0, "") }.indexAt(0, TranscriptLine::startMs))
    }
}
