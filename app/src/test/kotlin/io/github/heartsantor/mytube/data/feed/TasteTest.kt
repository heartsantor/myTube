package io.github.heartsantor.mytube.data.feed

import io.github.heartsantor.mytube.data.remote.Topic
import io.github.heartsantor.mytube.model.Video
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TasteTest {
    private fun watched(title: String, count: Int, channel: String = "", isLive: Boolean = false) =
        List(count) { Video("$title$it", title, channelName = channel, isLive = isLive) }

    @Test
    fun `finds topics in titles and channel names`() {
        assertEquals(listOf(Topic.GAMING), likedTopics(emptyList(), watched("Minecraft: building a house", 5)))
        assertEquals(listOf(Topic.SPORTS), likedTopics(emptyList(), watched("India vs Australia", 5, "ICC Cricket")))
        assertEquals(listOf(Topic.MUSIC), likedTopics(emptyList(), watched("নতুন বাংলা গান ২০২৬", 5)))
        assertEquals(listOf(Topic.LIVE), likedTopics(emptyList(), watched("Radio", 5, isLive = true)))
    }

    @Test
    fun `looks for whole words only`() {
        assertEquals(emptyList<Topic>(), likedTopics(emptyList(), watched("The newsletter of a discoverer", 9)))
    }

    @Test
    fun `a few videos among many are no interest`() {
        assertEquals(emptyList<Topic>(), likedTopics(emptyList(), watched("My podcast", 2)))
        assertEquals(listOf(Topic.GAMING), likedTopics(emptyList(), watched("My podcast", 4) + watched("Roblox", 96)))
    }

    @Test
    fun `what is watched most comes first, also before what was picked`() {
        val videos = watched("Roblox", 30) + watched("Football", 10)
        assertEquals(listOf(Topic.GAMING, Topic.NEWS, Topic.SPORTS), likedTopics(listOf(Topic.NEWS), videos))
    }

    @Test
    fun `the plan contains every topic, and among liked ones now and then another`() {
        val plan = topicPlan(listOf(Topic.GAMING, Topic.NEWS, Topic.LIVE))
        assertEquals(Topic.entries.toSet(), plan.toSet())
        assertEquals(listOf(Topic.GAMING, Topic.NEWS, Topic.MUSIC, Topic.LIVE, Topic.GAMING, Topic.SPORTS), plan.take(6))
    }

    @Test
    fun `the plan works with one, all and no liked topics`() {
        assertEquals(listOf(Topic.NEWS, Topic.MUSIC, Topic.NEWS, Topic.GAMING), topicPlan(listOf(Topic.NEWS)).take(4))
        assertEquals(Topic.entries.toSet(), topicPlan(Topic.entries).toSet())
        assertTrue(Topic.LIVE !in topicPlan(emptyList()))
    }
}
