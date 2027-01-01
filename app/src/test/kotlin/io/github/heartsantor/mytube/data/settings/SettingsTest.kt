package io.github.heartsantor.mytube.data.settings

import io.github.heartsantor.mytube.data.settings.StartPage.HOME
import io.github.heartsantor.mytube.data.settings.StartPage.LIBRARY
import io.github.heartsantor.mytube.data.settings.StartPage.SHORTS
import io.github.heartsantor.mytube.data.settings.StartPage.SUBSCRIPTIONS
import io.github.heartsantor.mytube.ui.Tab
import io.github.heartsantor.mytube.ui.settings.pagesToSort
import io.github.heartsantor.mytube.ui.shownFor
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsTest {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private fun read(text: String) = json.decodeFromString<Settings>(text)

    @Test
    fun `the old switch for Shorts means every place`() {
        assertTrue(read("""{"hideShorts":true,"hideComments":true}""").hideShorts)
        assertTrue(read("""{"hideShorts":true,"hideComments":true}""").hideComments)
        assertEquals(emptySet<ShortsPlace>(), read("""{"hideShorts":false}""").hideShortsIn)
        assertEquals(setOf(ShortsPlace.SEARCH), read("""{"hideShortsIn":["SEARCH","MOON"]}""").hideShortsIn)
        assertFalse(Settings(hideShortsIn = setOf(ShortsPlace.HOME)).hideShorts)
    }

    @Test
    fun `settings come back as they were written`() {
        val settings = Settings(hideShortsIn = setOf(ShortsPlace.HOME), pages = listOf(LIBRARY, HOME), appLockMin = 5, maxVideoSec = 600)
        assertEquals(settings, read(json.encodeToString(settings)))
        assertEquals(listOf(HOME), read("""{"pages":["HOME","MUSIC"]}""").pages)
    }

    @Test
    fun `Home and You are always in the menu`() {
        assertEquals(StartPage.entries, Settings().menuPages)
        assertEquals(listOf(SUBSCRIPTIONS, HOME, LIBRARY), Settings(pages = listOf(SUBSCRIPTIONS)).menuPages)
        val withoutShorts = Settings(pages = listOf(SHORTS, LIBRARY, HOME), hideShortsIn = ShortsPlace.entries.toSet(), startPage = SUBSCRIPTIONS)
        assertEquals(listOf(LIBRARY, HOME), withoutShorts.menuPages)
        assertEquals(HOME, withoutShorts.firstPage)
        assertEquals(listOf(LIBRARY, HOME, SHORTS, SUBSCRIPTIONS), withoutShorts.pagesToSort())
    }

    @Test
    fun `the menu follows the settings`() {
        val touch = Tab.entries.filter { it.onTouch }
        val tv = Tab.entries.filter { it.onTv }
        val pages = listOf(LIBRARY, HOME)
        assertEquals(listOf(Tab.LIBRARY, Tab.HOME), touch.shownFor(pages, Tab.HOME))
        assertEquals(listOf(Tab.LIBRARY, Tab.HOME, Tab.SHORTS), touch.shownFor(pages, Tab.SHORTS))
        assertEquals(listOf(Tab.SEARCH, Tab.LIBRARY, Tab.HOME, Tab.SETTINGS), tv.shownFor(pages, Tab.SEARCH))
    }
}
