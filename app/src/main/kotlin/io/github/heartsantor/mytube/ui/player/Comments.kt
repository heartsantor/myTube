package io.github.heartsantor.mytube.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.remote.CommentThread
import io.github.heartsantor.mytube.model.Comment
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.YouTubeIds
import io.github.heartsantor.mytube.player.PlaybackState
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.PagedList
import io.github.heartsantor.mytube.ui.components.Avatar
import io.github.heartsantor.mytube.ui.components.LoadingBox
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.cardClickable
import kotlinx.coroutines.delay

class PlayerViewModel(private val container: AppContainer) : ViewModel() {
    class Comments(val videoId: String, val chatToken: String?, val list: PagedList<CommentThread>) {
        var disabled by mutableStateOf(false)
        var liveChat by mutableStateOf(false)
    }

    private var current: Comments? = null

    /** Loaded when first looked at, then kept until another video plays. */
    fun comments(videoId: String, liveChat: String?): Comments {
        current?.takeIf { it.videoId == videoId && it.chatToken == liveChat }?.let { return it }
        lateinit var created: Comments
        created = Comments(
            videoId,
            liveChat,
            PagedList(viewModelScope, { it.comment.id }, keepLast = MAX_COMMENTS) {
                val page = container.youTube.comments(videoId, liveChat)
                created.disabled = page.disabled
                created.liveChat = page.isLiveChat
                page.comments
            },
        )
        current = created
        return created
    }

    private companion object {
        const val MAX_COMMENTS = 2_000
    }
}

@Composable
fun CommentsPanel(state: PlaybackState, model: PlayerViewModel) {
    val video = state.video ?: return
    // Whether a stream has a chat is only known once its page has loaded.
    if (video.isLive && state.details == null) return LoadingBox()
    val liveChat = state.details?.liveChat
    val comments = remember(video.id, liveChat) { model.comments(video.id, liveChat) }
    val list by comments.list.state.collectAsStateWithLifecycle()

    val listState = rememberLazyListState()
    if (comments.liveChat) {
        // Follow new messages, unless the user scrolled up to read older ones.
        DisposableEffect(list.items.lastOrNull()?.comment?.id) {
            if (listState.firstVisibleItemIndex == 0) listState.requestScrollToItem(0)
            onDispose {}
        }
        LaunchedEffect(comments) {
            while (true) {
                delay(LIVE_CHAT_INTERVAL_MS)
                comments.list.loadMore()
            }
        }
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        listState,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        // A chat is read from the bottom, where new messages arrive.
        reverseLayout = comments.liveChat,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(if (comments.liveChat) list.items.asReversed() else list.items, key = { it.comment.id }) { CommentItem(it) }
        when {
            comments.disabled -> item { MessageBox(stringResource(R.string.comments_disabled)) }
            list.error != null -> item {
                MessageBox(stringResource(R.string.load_failed), stringResource(R.string.try_again), comments.list::loadMore)
            }
            list.loading && list.items.isEmpty() -> item { LoadingBox() }
            list.hasMore && !comments.liveChat -> item {
                LaunchedEffect(list.items.size) { comments.list.loadMore() }
                LoadingBox()
            }
        }
    }
}

@Composable
private fun CommentItem(thread: CommentThread) {
    val scope = rememberCoroutineScope()
    var replies by remember { mutableStateOf<PagedList<CommentThread>?>(null) }
    val loadReplies = thread.replies
    Column {
        CommentBody(thread.comment)
        if (loadReplies != null && thread.comment.replyCount > 0) {
            TextButton(
                { replies = if (replies == null) PagedList(scope, { it.comment.id }, first = loadReplies) else null },
                Modifier.padding(start = 40.dp),
            ) { Text(pluralStringResource(R.plurals.replies, thread.comment.replyCount, thread.comment.replyCount)) }
        }
        replies?.let { list ->
            val state by list.state.collectAsStateWithLifecycle()
            Column(Modifier.padding(start = 40.dp)) {
                state.items.forEach { CommentBody(it.comment) }
                if (state.loading) LoadingBox()
                else if (state.hasMore || state.error != null) {
                    TextButton(list::loadMore) { Text(stringResource(R.string.more_replies)) }
                }
            }
        }
    }
}

@Composable
private fun CommentBody(comment: Comment) {
    // Focusable, so a remote can scroll through the comments one by one.
    Row(
        Modifier.fillMaxWidth().cardClickable(RoundedCornerShape(12.dp)) {}.padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Avatar(comment.authorAvatar, 32.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (comment.pinned) SmallIcon(Icons.Filled.PushPin, stringResource(R.string.comment_pinned))
                Text(
                    comment.author,
                    Modifier.weight(1f, fill = false).clip(RoundedCornerShape(6.dp)).then(
                        if (comment.byUploader) Modifier.background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 6.dp)
                        else Modifier,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                )
                Text(
                    comment.publishedText.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            HtmlText(comment.textHtml)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (comment.likes != null) {
                    SmallIcon(Icons.Filled.ThumbUp, null)
                    Text(comment.likes, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (comment.hearted) SmallIcon(Icons.Filled.Favorite, null)
            }
        }
    }
}

@Composable
private fun SmallIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String?) =
    Icon(icon, label, Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
fun DescriptionPanel(state: PlaybackState) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
        HtmlText(state.details?.descriptionHtml.orEmpty())
    }
}

/** Text with working links. Timestamps jump, YouTube links stay in the app, the rest opens in the browser. */
@Composable
fun HtmlText(html: String, modifier: Modifier = Modifier) {
    val playback = LocalContainer.current.playback
    val actions = LocalActions.current
    val browser = LocalUriHandler.current
    val linkColor = MaterialTheme.colorScheme.primary
    val text = remember(html, linkColor) {
        AnnotatedString.fromHtml(html, TextLinkStyles(SpanStyle(color = linkColor))) { link ->
            val url = (link as? LinkAnnotation.Url)?.url ?: return@fromHtml
            when (val target = YouTubeIds.parse(url)) {
                is YouTubeIds.Link.Video ->
                    if (target.id == playback.state.value.video?.id) playback.player.seekTo(target.startSec * 1000)
                    else playback.play(Video(target.id, ""), startMs = target.startSec.takeIf { it > 0 }?.times(1000))
                is YouTubeIds.Link.Channel -> actions.openChannel(target.id)
                is YouTubeIds.Link.Playlist -> actions.openPlaylist(target.id)
                // A link without any app to open it is not worth a crash.
                null -> runCatching { browser.openUri(url) }
            }
        }
    }
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium)
}

private const val LIVE_CHAT_INTERVAL_MS = 4_000L
