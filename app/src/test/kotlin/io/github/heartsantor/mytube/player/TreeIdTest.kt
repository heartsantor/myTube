package io.github.heartsantor.mytube.player

import org.junit.Assert.assertEquals
import org.junit.Test

class TreeIdTest {
    @Test
    fun `comes back as it was`() {
        listOf(TreeId("liked"), TreeId("playlist/7", 0), TreeId("search/a|b 3|c", 12), TreeId("search/a|b"), TreeId("search/5|6"), TreeId(""))
            .forEach { assertEquals(it, TreeId.of(it.toString())) }
    }

    @Test
    fun `something strange is a list that does not exist`() {
        assertEquals(TreeId("x|liked"), TreeId.of("x|liked"))
    }
}
