package io.github.heartsantor.mytube.data.feed

import io.github.heartsantor.mytube.data.remote.Topic
import io.github.heartsantor.mytube.model.Video
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FeedFileTest {
    @get:Rule
    val folder = TemporaryFolder()
    private val path by lazy { File(folder.root, "home.json") }

    private fun feed(videos: List<Video>) = StoredFeed(5, "BD", listOf(Topic.NEWS), videos, shorts = listOf(Video("s", "Short", isShort = true)))

    @Test
    fun `comes back as it was`() = runTest {
        val feed = feed(List(3) { Video("v$it", "Title \"$it\" – শিরোনাম", channelName = "C", publishedAt = 7, moving = "m") })
        FeedFile(path).write(feed)
        assertEquals(feed, FeedFile(path).read())
        assertEquals(listOf("home.json"), folder.root.list()?.toList())
    }

    @Test
    fun `keeps the first forty and no live streams`() = runTest {
        FeedFile(path).write(feed(listOf(Video("live", "", isLive = true)) + List(60) { Video("v$it", "") }))
        assertEquals(List(40) { "v$it" }, FeedFile(path).read()?.videos?.map(Video::id))
    }

    @Test
    fun `nothing, an empty or a broken file is no feed`() = runTest {
        assertNull(FeedFile(path).read())
        FeedFile(path).write(feed(emptyList()))
        assertNull(FeedFile(path).read())
        path.writeText("{\"builtAt\":1,\"videos\":[{\"id\"")
        assertNull(FeedFile(path).read())
        path.writeText("{\"builtAt\":1,\"country\":\"BD\",\"liked\":[\"GONE\"],\"videos\":[]}")
        assertNull(FeedFile(path).read())
    }

    @Test
    fun `a place that cannot be written to does no harm`() = runTest {
        FeedFile(File(folder.root, "missing/home.json")).write(feed(listOf(Video("v", ""))))
    }
}
