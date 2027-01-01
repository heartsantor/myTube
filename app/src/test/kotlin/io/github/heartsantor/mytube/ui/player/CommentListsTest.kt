package io.github.heartsantor.mytube.ui.player

import androidx.compose.ui.text.AnnotatedString
import io.github.heartsantor.mytube.data.remote.ResultPage
import io.github.heartsantor.mytube.model.Comment
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CommentListsTest {
    private fun item(id: String) = CommentItem(
        Comment(id, "author", null, "text", null, null, replyCount = 1, pinned = false, hearted = false, byUploader = false),
        AnnotatedString("text"),
        age = null,
        replies = { ResultPage(emptyList(), null) },
    )

    private fun TestScope.lists() = CommentLists(backgroundScope, "https://www.youtube.com/watch?v=aqz-KE-bpKQ") { error("Nobody has asked for the comments") }

    @Test
    fun `goes back through replies of replies one by one`() = runTest {
        val lists = lists()
        lists.openReplies(item("comment"))
        lists.openReplies(item("reply"))
        assertEquals("reply", lists.replies?.to?.comment?.id)
        lists.closeReplies()
        assertEquals("comment", lists.replies?.to?.comment?.id)
        assertEquals("reply", lists.lastReplies)
        lists.closeReplies()
        assertNull(lists.replies)
        assertEquals("comment", lists.lastReplies)
    }

    @Test
    fun `finds words in the text and in the name`() {
        val items = listOf(item("a"), item("b"))
        assertEquals(items, items.with(" "))
        assertEquals(items, items.with(" TEXT "))
        assertEquals(items, items.with("auth"))
        assertEquals(emptyList<CommentItem>(), items.with("else"))
    }

    @Test
    fun `a comment has an address on its page`() = runTest {
        val comment = item("c").comment
        assertEquals("https://www.youtube.com/watch?v=aqz-KE-bpKQ&lc=c", lists().link(comment))
        val post = CommentLists(backgroundScope, "https://www.youtube.com/post/Ugkx1") { error("Not needed") }
        assertEquals("https://www.youtube.com/post/Ugkx1?lc=c", post.link(comment))
        assertNull(post.videoId)
    }

    @Test
    fun `a second tap changes nothing`() = runTest {
        val lists = lists()
        val comment = item("comment")
        lists.openReplies(comment)
        lists.openReplies(comment)
        lists.closeReplies()
        assertNull(lists.replies)
        lists.closeReplies()
        assertNull(lists.replies)
    }
}
