package io.github.heartsantor.mytube.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class OtherPlayersTest {
    @Test
    fun `neither browsers nor this app`() {
        val openVideo = listOf("browser", "own", "player", "other.player")
        assertEquals(listOf("player", "other.player"), playersAmong(openVideo, openAnything = listOf("browser", "link.cleaner"), own = "own"))
        assertEquals(emptyList<String>(), playersAmong(listOf("browser", "own"), listOf("browser"), "own"))
    }
}
