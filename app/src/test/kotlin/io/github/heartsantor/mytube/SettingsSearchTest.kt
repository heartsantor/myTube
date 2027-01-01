package io.github.heartsantor.mytube

import io.github.heartsantor.mytube.data.settings.PreviewMode
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.data.settings.ShortsPlace
import io.github.heartsantor.mytube.data.settings.StartPage
import io.github.heartsantor.mytube.ui.settings.ChoiceLine
import io.github.heartsantor.mytube.ui.settings.Device
import io.github.heartsantor.mytube.ui.settings.Line
import io.github.heartsantor.mytube.ui.settings.SettingsPage
import io.github.heartsantor.mytube.ui.settings.SwitchLine
import io.github.heartsantor.mytube.ui.settings.searchRank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {
    private val phone = Device(isTv = false, hasPip = true, hasMovingPictures = true, asksForLinks = true, takesWidgets = true)
    private val tv = Device(isTv = true, hasPip = false, hasMovingPictures = true, asksForLinks = false, takesWidgets = false)

    private fun lines(device: Device) = SettingsPage.entries.flatMap { it.items(device) }.filterIsInstance<Line>()

    @Test
    fun `titles count more than other names`() {
        assertEquals(2, searchRank("dark", "Dark theme", "night, colors"))
        assertEquals(1, searchRank("night", "Theme", "night, colors"))
        assertEquals(0, searchRank("sound", "Theme", "night, colors"))
        assertEquals("only the first letters", 1, searchRank("col", "Theme", "night, colors"))
        assertEquals("every word is needed", 0, searchRank("theme sound", "Theme", "night, colors"))
        assertEquals(3, searchRank("theme  night ", "Theme", "night, colors"))
        listOf("wifi", "wi-fi", "WiFi").forEach { assertEquals(it, 2, searchRank(it, "Only on Wi-Fi", "")) }
    }

    @Test
    fun `a page has no line twice`() {
        listOf(phone, tv).forEach { device ->
            SettingsPage.entries.forEach { page ->
                val ids = page.items(device).map { it.id }
                assertEquals(page.name, ids.distinct(), ids)
            }
        }
    }

    @Test
    fun `a page is found by its route`() {
        assertEquals(SettingsPage.BACKUP, SettingsPage.of("backup"))
        assertEquals(SettingsPage.HIDDEN_WORDS, SettingsPage.of(SettingsPage.HIDDEN_WORDS.route(5).page))
        assertEquals(null, SettingsPage.of("something else"))
        assertEquals(null, SettingsPage.of(null))
    }

    @Test
    fun `the present value can always be chosen`() {
        listOf(phone, tv).forEach { device ->
            lines(device).filterIsInstance<ChoiceLine<*>>().forEach { line ->
                assertTrue("line ${line.id}", line.get(Settings()) in line.options(Settings()))
            }
        }
    }

    @Test
    fun `switches change what they show`() {
        lines(phone).filterIsInstance<SwitchLine>().forEach { line ->
            val on = line.set(Settings(), true)
            val off = line.set(on, false)
            assertTrue("line ${line.id}", line.isOn(on))
            assertFalse("line ${line.id}", line.isOn(off))
        }
    }

    @Test
    fun `the data saver only covers the choices for mobile data`() {
        val saving = lines(phone).filterIsInstance<SwitchLine>().single { !it.isOn(Settings()) && it.isOn(Settings(dataSaver = true)) }
        val before = Settings(maxHeightMobile = 1080, previews = PreviewMode.ALWAYS)
        assertEquals("they are back afterwards", before, saving.set(saving.set(before, true), false))
        val blocked = lines(phone).filterIsInstance<ChoiceLine<*>>().filter { it.blocked(Settings()) == null && it.blocked(Settings(dataSaver = true)) != null }
        assertEquals("quality, exact limit and previews", 3, blocked.size)
    }

    @Test
    fun `hidden Shorts cannot be the start page`() {
        val startPage = SettingsPage.GENERAL.items(phone).filterIsInstance<ChoiceLine<*>>().single { it.get(Settings()) is StartPage }
        val hidden = Settings(startPage = StartPage.SHORTS, hideShortsIn = ShortsPlace.entries.toSet())
        assertEquals(StartPage.HOME, hidden.firstPage)
        assertEquals(StartPage.HOME, startPage.get(hidden))
        assertFalse(StartPage.SHORTS in startPage.options(hidden))
        assertEquals("it is back with the Shorts", StartPage.SHORTS, startPage.get(hidden.copy(hideShortsIn = setOf(ShortsPlace.HOME))))
        assertTrue(StartPage.SHORTS in startPage.options(Settings()))
    }

    @Test
    fun `moving previews are only offered where pictures can move`() {
        fun offers(device: Device) = SettingsPage.GENERAL.items(device).filterIsInstance<ChoiceLine<*>>().any { it.get(Settings()) is PreviewMode }
        assertTrue(offers(phone))
        assertTrue(offers(tv))
        assertFalse(offers(phone.copy(hasMovingPictures = false)))
    }
}
