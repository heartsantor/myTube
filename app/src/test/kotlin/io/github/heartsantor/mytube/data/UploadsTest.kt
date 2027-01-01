package io.github.heartsantor.mytube.data

import io.github.heartsantor.mytube.model.Video
import org.junit.Assert.assertEquals
import org.junit.Test

class UploadsTest {
    private val day = 24 * 60 * 60_000L
    private val now = 1_000 * day

    private fun video(id: String, daysOld: Long?) = Video(id, id, publishedAt = daysOld?.let { now - it * day })

    private fun kept(vararg uploads: Video) = worthKeeping(uploads.toList(), now).map { it.id }

    @Test
    fun `old uploads are left out, or they would be new again with every check`() {
        assertEquals(listOf("new", "older"), kept(video("new", 1), video("older", 80), video("old", 91), video("oldest", 900)))
    }

    @Test
    fun `the last upload of a silent channel stays`() {
        assertEquals(listOf("last"), kept(video("last", 200), video("before", 300)))
        assertEquals(emptyList<String>(), kept())
    }

    @Test
    fun `running and planned streams stay`() {
        assertEquals(listOf("running", "planned"), kept(video("running", null), video("planned", -3), video("old", 100)))
    }
}
