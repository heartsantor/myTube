package io.github.heartsantor.mytube.ui.home

import io.github.heartsantor.mytube.data.remote.Topic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeListTest {
    @Test
    fun `liked topics come first and every list is there once`() {
        val lists = homeLists(listOf("chess"), listOf(Topic.NEWS, Topic.MUSIC))
        assertEquals(listOf(HomeList.All, HomeList.Own("chess"), HomeList.About(Topic.NEWS), HomeList.About(Topic.MUSIC)), lists.take(4))
        assertEquals(listOf(HomeList.Recent, HomeList.NewToYou), lists.takeLast(2))
        assertEquals(Topic.entries.size + 4, lists.distinct().size)
    }

    @Test
    fun `an own topic is there once however it is written`() {
        val topics = listOf("Chess", "street food")
        assertEquals(topics, topics.withTopic("chess"))
        assertEquals(topics + "দাবা", topics.withTopic("দাবা"))
        assertEquals(listOf("street food"), topics.withoutTopic("CHESS"))
        assertEquals(topics, topics.withoutTopic("food"))
    }

    @Test
    fun `shelves come after full rows`() {
        (1..8).forEach { columns ->
            val places = shelfPlaces(columns)
            assertEquals(0, places.unfinished % columns)
            assertEquals(0, places.shorts % columns)
            assertTrue(places.shorts >= 4 && places.shorts > places.unfinished)
        }
        assertEquals(ShelfPlaces(unfinished = 1, shorts = 4), shelfPlaces(1))
        assertEquals(ShelfPlaces(unfinished = 3, shorts = 6), shelfPlaces(3))
    }
}
