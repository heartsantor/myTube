package io.github.heartsantor.mytube.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.requestFocus
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.remote.CommentOrder
import io.github.heartsantor.mytube.model.Comment
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.PagedList
import io.github.heartsantor.mytube.ui.PagedState
import io.github.heartsantor.mytube.ui.components.AppSheet
import io.github.heartsantor.mytube.ui.components.Avatar
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.KeyboardOnOk
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.MetaLine
import io.github.heartsantor.mytube.ui.components.PillRow
import io.github.heartsantor.mytube.ui.components.RoundIconButton
import io.github.heartsantor.mytube.ui.components.browserIntent
import io.github.heartsantor.mytube.ui.components.cardClickable
import io.github.heartsantor.mytube.ui.components.shareLink
import io.github.heartsantor.mytube.ui.components.startsFocus
import io.github.heartsantor.mytube.ui.components.withLinkColor
import io.github.heartsantor.mytube.ui.counted
import io.github.heartsantor.mytube.ui.formatCount
import io.github.heartsantor.mytube.ui.formatMillis
import io.github.heartsantor.mytube.ui.playlist.OnNewResults
import io.github.heartsantor.mytube.ui.playlist.SearchField

/** After a conversation has been closed, a remote goes on at the comment it belongs to. */
@Composable
private fun CommentLists.rememberStart(items: List<CommentItem>): String? =
    remember { lastReplies?.takeIf { id -> items.any { it.comment.id == id } } }

@Composable
internal fun CommentsPanel(frame: PanelFrame, page: VideoPage) {
    val comments = page.comments
    LaunchedEffect(comments) { comments.start() }
    val replies = comments.replies
    if (replies == null) CommentsPage(frame, page) else key(replies) { RepliesPage(frame, page, replies) }
}

@Composable
private fun CommentsPage(frame: PanelFrame, page: VideoPage) {
    val comments = page.comments
    val list = rememberListState(page.place(comments.order))
    val shown = rememberShownComments(comments, list)
    val firstShown = remember(list) { list.firstVisibleItemIndex }

    PanelHeader(frame, stringResource(R.string.comments), comments.count.takeIf { it >= 0 }?.let { formatCount(it) }) {
        if (shown.state.items.isNotEmpty()) CommentSearchButton(comments)
    }
    if (comments.disabled) return MessageBox(stringResource(R.string.comments_disabled))
    CommentTools(comments, shown.state.items.size)
    LazyColumn(Modifier.fillMaxSize().imePadding(), list, contentPadding = PaddingValues(bottom = 24.dp)) {
        commentRows(comments, shown, firstShown)
    }
}

/** The comments on the screen. During a search these are only some of those that are loaded. */
internal class ShownComments(
    val items: List<CommentItem>,
    val paged: PagedList<CommentItem>,
    val state: PagedState<CommentItem>,
    /** Where a remote goes on after the replies to this comment. */
    val start: String?,
    /** Only the user can load more. */
    val stopped: Boolean,
)

@Composable
internal fun rememberShownComments(comments: CommentLists, list: LazyListState): ShownComments {
    val paged = comments.list(comments.order)
    val state = paged.collect()
    val query = comments.query.orEmpty()
    val items = remember(state.items, query) { state.items.with(query) }
    val stopped = loadAhead(list, paged, state, items.size)
    OnNewResults(query) { list.requestScrollToItem(0) }
    return ShownComments(items, paged, state, comments.rememberStart(items), stopped)
}

/** @param firstShown where a remote starts when the list opens */
internal fun LazyListScope.commentRows(comments: CommentLists, shown: ShownComments, firstShown: Int? = null) {
    itemsIndexed(shown.items, key = { _, item -> item.comment.id }, contentType = { _, _ -> "comment" }) { i, item ->
        val startsHere = if (shown.start == null) i == firstShown else item.comment.id == shown.start
        CommentRow(item, comments, Modifier.startsFocus(startsHere), onReplies = { comments.openReplies(item) })
    }
    item("end", contentType = "end") {
        val isEmpty = shown.items.isEmpty() && !shown.state.loading && shown.state.error == null
        if (isEmpty) MessageBox(stringResource(if (comments.query == null) R.string.watch_no_comments else R.string.comments_not_found))
        if (!isEmpty || shown.state.hasMore) PagedEnd(shown.state, shown.stopped, shown.paged::loadMore)
    }
}

@Composable
internal fun CommentSearchButton(comments: CommentLists) =
    RoundIconButton(Icons.Filled.Search, stringResource(R.string.comments_search), { comments.query = if (comments.query == null) "" else null })

/** The order of the comments, or the field to search in those that are [loaded]. */
@Composable
internal fun CommentTools(comments: CommentLists, loaded: Int) {
    val query = comments.query ?: return PillRow(
        CommentOrder.entries,
        comments.order,
        { stringResource(if (it == CommentOrder.TOP) R.string.watch_comments_top else R.string.watch_comments_newest) },
        { comments.order = it },
        padding = 16.dp,
    )
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
    BackHandler { comments.query = null }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), Arrangement.spacedBy(4.dp)) {
        KeyboardOnOk { modifier, readOnly ->
            SearchField(query, { comments.query = it }, stringResource(R.string.comments_search), modifier.fillMaxWidth().focusRequester(focus), readOnly)
        }
        MetaLine(counted(R.plurals.comments_searched, loaded.toLong()))
    }
}

@Composable
private fun RepliesPage(frame: PanelFrame, page: VideoPage, replies: Replies) {
    PanelHeader(frame, stringResource(R.string.watch_replies), formatCount(replies.to.comment.replyCount.toLong()), onBack = page.comments::closeReplies)
    ReplyList(page.comments, replies, page.place(replies))
}

/** A comment and under it what others have answered. */
@Composable
internal fun ReplyList(comments: CommentLists, replies: Replies, place: ListPlace) {
    BackHandler(onBack = comments::closeReplies)
    val state = replies.list.collect()
    val list = rememberListState(place)
    val stopped = loadAhead(list, replies.list, state, state.items.size)
    val start = comments.rememberStart(state.items)
    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 24.dp)) {
        item("comment", contentType = "comment") {
            CommentRow(replies.to, comments, Modifier.background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).startsFocus(start == null))
        }
        items(state.items, key = { it.comment.id }, contentType = { "reply" }) {
            CommentRow(it, comments, Modifier.padding(start = 24.dp).startsFocus(it.comment.id == start), small = true, onReplies = { comments.openReplies(it) })
        }
        item("end", contentType = "end") { PagedEnd(state, stopped, replies.list::loadMore) }
    }
}

/** @param onReplies null where the replies are already on the screen */
@Composable
private fun CommentRow(
    item: CommentItem,
    comments: CommentLists,
    modifier: Modifier = Modifier,
    small: Boolean = false,
    onReplies: (() -> Unit)? = null,
) {
    val comment = item.comment
    val unfolded = comment.id in comments.unfolded
    val isTv = LocalIsTv.current
    val actions = LocalActions.current
    val channelLabel = stringResource(R.string.go_to_channel)
    // A remote finds the channel in the menu.
    val opensChannel = if (isTv || comment.authorId.isEmpty()) Modifier
    else Modifier.clickable(onClickLabel = channelLabel, role = Role.Button) { actions.openChannel(comment.authorId) }
    var isCut by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    val openReplies = onReplies?.takeIf { item.replies != null && comment.replyCount > 0 }

    if (showMenu) CommentMenu(item, comments, openReplies) { showMenu = false }
    Row(
        modifier.fillMaxWidth().cardClickable(RoundedCornerShape(8.dp), onLongClick = { showMenu = true }) {
            when {
                isCut && !unfolded -> comments.unfolded += comment.id
                openReplies != null -> openReplies()
                // The links in a text cannot be reached with a remote, the menu has them too.
                isTv -> showMenu = true
            }
        },
    ) {
        // All of the space around the picture belongs to it, so it is easy to hit.
        Box(opensChannel.padding(start = 16.dp, top = 10.dp, end = 12.dp, bottom = 12.dp)) {
            Avatar(comment.authorAvatar, if (small) 24.dp else 32.dp, name = comment.author.removePrefix("@"))
        }
        Column(Modifier.weight(1f).padding(end = if (isTv) 16.dp else 0.dp, bottom = 10.dp), Arrangement.spacedBy(4.dp)) {
            if (comment.pinned) {
                SmallMark(Icons.Filled.PushPin, stringResource(R.string.comment_pinned), Modifier.padding(top = 10.dp))
            }
            CommentAuthor(comment, item.age, opensChannel.padding(top = if (comment.pinned) 0.dp else 10.dp))
            Text(
                item.text.withLinkColor(),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = if (unfolded) Int.MAX_VALUE else FOLDED_LINES,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { isCut = it.hasVisualOverflow },
            )
            if (isCut && !unfolded) Text(stringResource(R.string.watch_read_more), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            CommentMarks(comment)
            if (openReplies != null) {
                Text(
                    pluralStringResource(R.plurals.replies, comment.replyCount, comment.replyCount) +
                        if (comment.creatorReplied) " · " + stringResource(R.string.watch_creator_replied) else "",
                    Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (!isTv) {
            IconButton({ showMenu = true }, Modifier.focusProperties { canFocus = false }) {
                Icon(Icons.Filled.MoreVert, stringResource(R.string.more_options), Modifier.size(18.dp), MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun CommentAuthor(comment: Comment, age: String?, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            comment.author,
            Modifier.weight(1f, fill = false).then(
                if (comment.byUploader) Modifier.background(colors.surfaceVariant, CircleShape).padding(horizontal = 8.dp, vertical = 2.dp) else Modifier,
            ),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (comment.byUploader) FontWeight.Bold else null,
            color = if (comment.byUploader) colors.onSurface else colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (comment.verified) Icon(Icons.Filled.CheckCircle, stringResource(R.string.verified), Modifier.size(12.dp), colors.onSurfaceVariant)
        val edited = if (comment.edited) stringResource(R.string.watch_edited) else null
        Text(
            listOfNotNull(age, edited).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun CommentMarks(comment: Comment) {
    if (comment.likes == null && !comment.hearted) return
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        if (comment.likes != null) {
            SmallMark(Icons.Outlined.ThumbUp, comment.likes, label = pluralStringResource(R.plurals.watch_likes, if (comment.likes == "1") 1 else 2))
        }
        if (comment.hearted) SmallMark(Icons.Filled.Favorite, stringResource(R.string.watch_hearted))
    }
}

/** @param label says what [text] means where the icon cannot be seen */
@Composable
private fun SmallMark(icon: ImageVector, text: String, modifier: Modifier = Modifier, label: String? = null) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, label, Modifier.size(14.dp), color)
        Text(text, style = MaterialTheme.typography.bodySmall, color = color)
    }
}

@Composable
private fun CommentMenu(item: CommentItem, comments: CommentLists, onReplies: (() -> Unit)?, onDismiss: () -> Unit) {
    val comment = item.comment
    val actions = LocalActions.current
    val links = LocalUriHandler.current
    val context = LocalContext.current
    val copy = rememberCopy()
    val isTv = LocalIsTv.current
    val url = comments.link(comment)
    fun done(action: () -> Unit): () -> Unit = {
        onDismiss()
        action()
    }
    AppSheet(onDismiss, comment.author) {
        if (isTv) {
            if (onReplies != null) ChoiceRow(stringResource(R.string.watch_show_replies), done(onReplies), icon = Icons.AutoMirrored.Outlined.Comment)
            item.text.jumps(comments.videoId).take(MAX_JUMPS).forEach { at ->
                val moment = "${comments.page}&t=${at / 1000}"
                ChoiceRow(stringResource(R.string.watch_go_to, formatMillis(at)), done { links.openUri(moment) }, icon = Icons.Outlined.PlayCircle)
            }
        } else {
            ChoiceRow(stringResource(R.string.watch_copy_text), done { copy(item.text.text) }, icon = Icons.Outlined.ContentCopy)
            ChoiceRow(stringResource(R.string.share), done { shareLink(context, comment.author, url) }, icon = Icons.Outlined.Share)
        }
        if (comment.authorId.isNotEmpty()) {
            ChoiceRow(stringResource(R.string.go_to_channel), done { actions.openChannel(comment.authorId) }, icon = Icons.Outlined.AccountCircle)
        }
        val browser = remember(url) { browserIntent(context, url) }
        if (browser != null && !isTv) {
            ChoiceRow(
                stringResource(R.string.watch_answer_in_browser),
                done { runCatching { context.startActivity(browser) } },
                icon = Icons.AutoMirrored.Filled.OpenInNew,
            )
        }
    }
}

/** The number of comments and the first one, as the way to all of them. */
@Composable
internal fun CommentsCard(first: CommentItem?, count: Long, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    PageCard(stringResource(R.string.comments), count.takeIf { it >= 0 }?.let { formatCount(it) }, onOpen, modifier) {
        Row(Modifier.heightIn(min = 36.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            when {
                first != null -> {
                    Avatar(first.comment.authorAvatar, 24.dp, name = first.comment.author.removePrefix("@"))
                    Text(first.text.text, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                count == 0L -> CardHint(stringResource(R.string.watch_no_comments))
                else -> CardHint(stringResource(R.string.watch_read_comments))
            }
        }
    }
}

/** A box on the page of a video that opens a panel. */
@Composable
internal fun PageCard(title: String, detail: String?, onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxWidth().background(colors.surfaceVariant.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
            .cardClickable(RoundedCornerShape(12.dp), onClick = onClick).padding(12.dp),
        Arrangement.spacedBy(6.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = colors.onSurface)
            if (detail != null) Text(detail, style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant)
        }
        content()
    }
}

@Composable
internal fun CardHint(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

private const val FOLDED_LINES = 4

/** More would fill the menu. */
private const val MAX_JUMPS = 5
