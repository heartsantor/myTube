package io.github.heartsantor.mytube.ui.player

import io.github.heartsantor.mytube.model.RemotePlaylist
import io.github.heartsantor.mytube.model.Video
import org.junit.Assert.assertEquals
import org.junit.Test

class RelatedListsTest {
    @Test
    fun `below a video are other videos, without Shorts and moving pictures`() {
        val items = listOf(
            Video("a", "A", moving = "https://example.org/a.webp"),
            Video("playing", "The same"),
            Video("short", "Short", isShort = true),
            RemotePlaylist("list", "List"),
        )
        assertEquals(listOf(Video("a", "A"), RemotePlaylist("list", "List")), belowVideo(items, "playing"))
    }
}
