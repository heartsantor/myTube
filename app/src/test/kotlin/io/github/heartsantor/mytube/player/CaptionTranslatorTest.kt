package io.github.heartsantor.mytube.player

import io.github.heartsantor.mytube.data.remote.TranscriptCue
import io.github.heartsantor.mytube.data.remote.translationLanguage
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CaptionTranslatorTest {
    private val cues = listOf(TranscriptCue(1_000, "one", 3_000), TranscriptCue(2_000, "two", 1_000), TranscriptCue(9_000, "three", 500))
    private val state = MutableStateFlow(PlaybackState(video = video("a")))
    private var changes = 0

    private fun TestScope.translator(load: suspend (String) -> List<TranscriptCue>?) =
        CaptionTranslator(this, state, { _, language, _ -> load(language) }) { changes++ }

    @Test
    fun `waits for the translation and shows it`() = runTest {
        translator { delay(4_000); cues }.translate("bn")
        runCurrent()
        assertEquals(Translation("bn"), state.value.translation)
        assertTrue(state.value.hasCaptionsOn)
        advanceUntilIdle()
        assertEquals(Translation("bn", cues), state.value.translation)
        assertEquals(1, changes)
    }

    @Test
    fun `says when there is none`() = runTest {
        translator { null }.translate("bn")
        advanceUntilIdle()
        assertEquals(Translation("bn", refused = true), state.value.translation)
        translator { throw IOException() }.translate("de")
        advanceUntilIdle()
        assertEquals(Translation("de", refused = true), state.value.translation)
    }

    @Test
    fun `only the language chosen last counts, and nothing after leaving`() = runTest {
        val translator = translator { if (it == "bn") delay(4_000); cues }
        translator.translate("bn")
        runCurrent()
        translator.translate("de")
        advanceUntilIdle()
        assertEquals("de", state.value.translation?.language)
        translator.translate("bn")
        runCurrent()
        translator.cancel()
        advanceUntilIdle()
        assertNull(state.value.translation)
    }

    @Test
    fun `the newest of several lines is shown until it is over`() {
        val translation = Translation("bn", cues)
        assertNull(translation.cueAt(999))
        assertEquals("one", translation.cueAt(1_000)?.text)
        assertEquals("two", translation.cueAt(2_500)?.text)
        assertNull(translation.cueAt(3_500))
        assertEquals("three", translation.cueAt(9_499)?.text)
        assertNull(translation.cueAt(9_500))
        assertNull(Translation("bn").cueAt(0))
    }

    @Test
    fun `the language of the phone in the words of YouTube`() {
        fun code(tag: String) = translationLanguage(Locale.forLanguageTag(tag))
        assertEquals("bn", code("bn-BD"))
        assertEquals("iw", code("he-IL"))
        assertEquals("id", code("id"))
        assertEquals("no", code("nb-NO"))
        assertEquals("zh-Hant", code("zh-TW"))
        assertEquals("zh-Hans", code("zh-CN"))
        assertNull(code("tlh"))
    }
}
