package io.github.heartsantor.mytube.ui.player

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.AnnotatedString
import io.github.heartsantor.mytube.data.remote.CommentOrder
import io.github.heartsantor.mytube.data.remote.CommentPage
import io.github.heartsantor.mytube.data.remote.CommentThread
import io.github.heartsantor.mytube.data.remote.ResultPage
import io.github.heartsantor.mytube.model.Comment
import io.github.heartsantor.mytube.model.YouTubeIds
import io.github.heartsantor.mytube.ui.PagedList
import io.github.heartsantor.mytube.ui.formatAge
import java.util.EnumMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A comment that is ready to be drawn. */
@Immutable
class CommentItem(
    val comment: Comment,
    val text: AnnotatedString,
    val age: String?,
    val replies: (suspend () -> ResultPage<CommentItem>)?,
)

/** The replies to one comment. */
@Stable
class Replies(val to: CommentItem, val list: PagedList<CommentItem>)

/** @property page the address of the video or post the comments are about */
@Stable
class CommentLists(
    private val scope: CoroutineScope,
    val page: String,
    private val load: suspend (CommentOrder) -> CommentPage,
) {
    /** Null for comments of a post. */
    val videoId = (YouTubeIds.parse(page) as? YouTubeIds.Link.Video)?.id

    var order by mutableStateOf(CommentOrder.TOP)

    /** What to look for in the comments that are loaded. Null while nobody searches. */
    var query by mutableStateOf<String?>(null)

    /** -1 until it is known. */
    var count by mutableLongStateOf(-1)
        private set
    var disabled by mutableStateOf(false)
        private set

    /** Nothing is loaded before somebody wants to see it. */
    var isStarted by mutableStateOf(false)
        private set

    /** Replies can have replies, so there is a way back through them. */
    private val conversations = mutableStateListOf<Replies>()

    /** The conversation that is open instead of the list. */
    val replies: Replies? get() = conversations.lastOrNull()

    /** The comment whose replies were closed last. */
    var lastReplies: String? = null
        private set

    /** Long comments that have been unfolded. */
    val unfolded = mutableStateSetOf<String>()

    private val lists = EnumMap<CommentOrder, PagedList<CommentItem>>(CommentOrder::class.java)

    fun start() {
        isStarted = true
    }

    fun list(order: CommentOrder): PagedList<CommentItem> = lists.getOrPut(order) {
        PagedList(scope, { it.comment.id }) {
            val page = load(order)
            disabled = page.disabled
            if (page.count >= 0) count = page.count
            page.comments.prepared()
        }
    }

    /** Opens the page with this comment on top. */
    fun link(comment: Comment) = page + (if ('?' in page) "&" else "?") + "lc=" + comment.id

    fun openReplies(item: CommentItem) {
        val load = item.replies ?: return
        // A second tap may come before the first one has changed the page.
        if (replies?.to === item) return
        conversations += Replies(item, PagedList(scope, { it.comment.id }, first = load))
    }

    fun closeReplies() {
        lastReplies = conversations.removeLastOrNull()?.to?.comment?.id
    }
}

/** Those that have the words of a search in them or in the name of their author. */
internal fun List<CommentItem>.with(words: String): List<CommentItem> =
    if (words.isBlank()) this else filter { it.text.text.contains(words.trim(), ignoreCase = true) || it.comment.author.contains(words.trim(), ignoreCase = true) }

private suspend fun ResultPage<CommentThread>.prepared(): ResultPage<CommentItem> = withContext(Dispatchers.Default) {
    ResultPage(items.map { it.prepared() }, next?.let { more -> { more().prepared() } })
}

private fun CommentThread.prepared() = CommentItem(
    comment = comment,
    text = htmlText(comment.textHtml),
    age = comment.publishedAt?.let(::formatAge) ?: comment.publishedText,
    replies = replies?.let { more -> { more().prepared() } },
)
