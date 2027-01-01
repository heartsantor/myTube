package io.github.heartsantor.mytube.ui.subscriptions

import io.github.heartsantor.mytube.data.local.SubscriptionEntity
import io.github.heartsantor.mytube.data.local.joinGroups
import io.github.heartsantor.mytube.ui.components.allGroups
import java.util.concurrent.TimeUnit.DAYS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelListTest {
    private val now = 1_800_000_000_000
    private val channels = listOf("Blender" to "Art", "Chess" to null, "Cooking" to "Home", "Drawing" to "Home\nArt")
        .map { (name, group) -> SubscriptionEntity(name, name, null, 0, groupNames = group) }

    private fun list(query: String = "", group: String? = null, order: ChannelOrder = ChannelOrder.NAME) =
        listChannels(channels, query, group, order, mapOf("Chess" to now, "Drawing" to now - 5), mapOf("Cooking" to 4, "Drawing" to 7)).map { it.id }

    @Test
    fun `finds channels by any part of the name`() {
        assertEquals(listOf("Cooking", "Drawing"), list(query = " ING "))
        assertEquals(emptyList<String>(), list(query = "x"))
    }

    @Test
    fun `shows one group, or all when it is gone`() {
        assertEquals(listOf("Cooking", "Drawing"), list(group = "Home"))
        assertEquals(listOf("Blender", "Drawing"), list(group = "Art"))
        assertEquals(channels.map { it.channelId }, list(group = "Deleted"))
    }

    @Test
    fun `a channel can be in several groups`() {
        assertEquals(listOf("Art", "Home"), channels.allGroups())
        assertEquals(listOf("Home", "Art"), channels.last().groups)
        assertEquals("Home\nArt", joinGroups(listOf(" Home", "Art", "", "Home")))
        assertEquals(null, joinGroups(emptyList()))
        assertEquals("one name stays one", "My group", joinGroups(listOf("My\ngroup")))
    }

    @Test
    fun `sorts by upload and by how much was watched`() {
        assertEquals(listOf("Chess", "Drawing", "Blender", "Cooking"), list(order = ChannelOrder.UPLOAD))
        assertEquals(listOf("Drawing", "Cooking", "Blender", "Chess"), list(order = ChannelOrder.WATCHED))
    }

    @Test
    fun `marks channels that have been silent for a year`() {
        fun isSilent(newest: Long?) = ListedChannel(channels[0], newest).isSilent(now)
        assertTrue(isSilent(now - DAYS.toMillis(400)))
        assertFalse(isSilent(now - DAYS.toMillis(300)))
        assertFalse(isSilent(null))
    }
}
