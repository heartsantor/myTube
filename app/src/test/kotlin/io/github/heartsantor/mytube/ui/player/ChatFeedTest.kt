package io.github.heartsantor.mytube.ui.player

import androidx.compose.ui.text.AnnotatedString
import io.github.heartsantor.mytube.data.remote.ChatPage
import io.github.heartsantor.mytube.data.remote.ChatReplayPage
import io.github.heartsantor.mytube.model.ChatMessage
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ChatFeedTest {
    private fun message(id: String, positionMs: Long? = null) =
        ChatMessage(id, "author", "", null, "text", ChatMessage.Kind.TEXT, positionMs = positionMs)

    private fun item(message: ChatMessage) = ChatItem(message, AnnotatedString(message.textHtml))

    private fun items(vararg positions: Long) = positions.map { item(message("$it", it)) }

    private val ChatFeed.ids get() = messages.map { it.message.id }

    private fun feed(live: suspend (String) -> ChatPage) = ChatFeed(live, { _, _ -> ChatReplayPage(emptyList(), null) }, ::item)

    @Test
    fun `reads page after page until the chat is over`() = runTest {
        val feed = feed { token ->
            if (token == "first") ChatPage(listOf(message("1"), message("2")), "second", 5_000) else ChatPage(listOf(message("2"), message("3")), null, 5_000)
        }
        feed.follow("first")
        assertEquals(listOf("1", "2", "3"), feed.ids)
        assertEquals(ChatFeed.Status.OVER, feed.status)
    }

    @Test
    fun `keeps only the newest messages`() = runTest {
        val feed = feed { ChatPage(List(KEPT_MESSAGES + 50) { message("$it") }, null, 1_000) }
        feed.follow("first")
        assertEquals(KEPT_MESSAGES, feed.messages.size)
        assertEquals("50", feed.ids.first())
    }

    @Test
    fun `tries again after a lost connection, but not after a refusal`() = runTest {
        var requests = 0
        val feed = feed { if (++requests < 3) throw IOException() else ChatPage(listOf(message("1")), null, 1_000) }
        feed.follow("first")
        assertEquals(listOf("1"), feed.ids)

        requests = 0
        val refused = feed { requests++; throw IllegalStateException() }
        refused.follow("first")
        assertEquals(ChatFeed.Status.FAILED, refused.status)
        assertEquals(1, requests)
    }

    @Test
    fun `gives up when the connection stays lost`() = runTest {
        val feed = feed { throw IOException() }
        feed.follow("first")
        assertEquals(ChatFeed.Status.FAILED, feed.status)
    }

    @Test
    fun `shows what was written until now`() {
        val window = ReplayWindow.startingAt(10_000, items(12_000, 11_000, 40_000), "next")
        assertEquals(emptyList<ChatItem>(), window.shownAt(10_500))
        assertEquals(listOf("11000", "12000"), window.shownAt(12_000).map { it.message.id })
        assertEquals(3, window.shownAt(90_000).size)
    }

    @Test
    fun `loads on shortly before the end and starts over after a jump`() {
        val window = ReplayWindow.startingAt(10_000, items(11_000, 40_000), "next")
        assertNull(window.nextAt(20_000))
        assertEquals("next", window.nextAt(36_000))
        assertTrue(window.reaches(10_000))
        assertTrue("a small step ahead is not a jump", window.reaches(45_000))
        assertFalse(window.reaches(9_000))
        assertFalse(window.reaches(200_000))
    }

    @Test
    fun `at the end of the chat there is nothing more to load`() {
        val window = ReplayWindow.startingAt(10_000, items(11_000), null)
        assertNull(window.nextAt(900_000))
        assertTrue(window.reaches(900_000))
    }

    @Test
    fun `an empty answer counts for a while`() {
        val window = ReplayWindow.startingAt(10_000, emptyList(), "next")
        assertNull(window.nextAt(15_000))
        assertEquals("next", window.nextAt(24_000))
        val longer = window.plus(emptyList(), "later", 24_000)
        assertNull(longer.nextAt(30_000))
        assertEquals("later", longer.nextAt(39_000))
    }

    @Test
    fun `a part that was added follows the one before`() {
        val window = ReplayWindow.startingAt(0, items(1_000, 20_000), "next").plus(items(20_000, 30_000), null, 18_000)
        assertEquals(listOf("1000", "20000", "30000"), window.messages.map { it.message.id })
        assertTrue(window.reaches(0))
    }

    @Test
    fun `lets go of old messages and reads them again after a jump back`() {
        val many = LongArray(KEPT_MESSAGES + 100) { it * 100L }
        val window = ReplayWindow.startingAt(0, items(*many), "next").plus(items(50_000), "later", many.last())
        assertEquals(KEPT_MESSAGES + 1, window.messages.size)
        assertFalse(window.reaches(0))
        assertEquals(KEPT_MESSAGES, window.shownAt(many.last()).size)
    }
}
