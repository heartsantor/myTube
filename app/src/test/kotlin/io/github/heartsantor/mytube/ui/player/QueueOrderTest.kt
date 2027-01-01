package io.github.heartsantor.mytube.ui.player

import io.github.heartsantor.mytube.model.Video
import org.junit.Assert.assertEquals
import org.junit.Test

class QueueOrderTest {
    private fun keys(vararg ids: String) = queueKeys(ids.map { Video(it, it) })

    @Test
    fun `the same video twice has two names`() {
        assertEquals(listOf("a#0", "b#0", "a#1"), keys("a", "b", "a"))
    }

    @Test
    fun `a name stays with its video when another one moves`() {
        assertEquals(keys("a", "b", "c").toSet(), keys("c", "a", "b").toSet())
    }

    @Test
    fun `a row takes the place of the one it is moved over`() {
        val order = keys("a", "b", "c", "d")
        assertEquals(keys("b", "c", "a", "d"), order.moved("a#0", "c#0"))
        assertEquals(keys("a", "d", "b", "c"), order.moved("d#0", "b#0"))
        assertEquals(order, order.moved("a#0", "a#0"))
    }

    @Test
    fun `a row that has just been removed moves nothing`() {
        val order = keys("a", "b")
        assertEquals(order, order.moved("x#0", "a#0"))
        assertEquals(order, order.moved("a#0", "x#0"))
    }
}
