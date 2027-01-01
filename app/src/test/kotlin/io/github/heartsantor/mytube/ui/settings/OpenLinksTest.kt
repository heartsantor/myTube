package io.github.heartsantor.mytube.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class OpenLinksTest {
    @Test
    fun `links only open here when they are allowed and an address is chosen`() {
        assertEquals(OpenedLinks.ALL, openedLinks(allowed = true, listOf(true, true)))
        assertEquals(OpenedLinks.SOME, openedLinks(allowed = true, listOf(true, false)))
        assertEquals(OpenedLinks.NONE, openedLinks(allowed = true, listOf(false, false)))
        assertEquals(OpenedLinks.NONE, openedLinks(allowed = false, listOf(true, true)))
        assertEquals(OpenedLinks.NONE, openedLinks(allowed = true, emptyList()))
    }
}
