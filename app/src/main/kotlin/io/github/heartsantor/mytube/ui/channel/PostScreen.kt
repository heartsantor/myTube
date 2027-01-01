package io.github.heartsantor.mytube.ui.channel

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.PostRoute
import io.github.heartsantor.mytube.ui.components.LoadFailed
import io.github.heartsantor.mytube.ui.components.LoadingBox
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.MetaLine
import io.github.heartsantor.mytube.ui.components.RoundIconButton
import io.github.heartsantor.mytube.ui.components.ScreenBar
import io.github.heartsantor.mytube.ui.components.ScreenPadding
import io.github.heartsantor.mytube.ui.components.rememberTextLinks
import io.github.heartsantor.mytube.ui.components.startsFocus
import io.github.heartsantor.mytube.ui.formatCount
import io.github.heartsantor.mytube.ui.player.CommentLists
import io.github.heartsantor.mytube.ui.player.CommentSearchButton
import io.github.heartsantor.mytube.ui.player.CommentTools
import io.github.heartsantor.mytube.ui.player.ListPlace
import io.github.heartsantor.mytube.ui.player.ReplyList
import io.github.heartsantor.mytube.ui.player.commentRows
import io.github.heartsantor.mytube.ui.player.rememberListState
import io.github.heartsantor.mytube.ui.player.rememberShownComments
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PostViewModel(private val container: AppContainer, private val route: PostRoute) : ViewModel() {
    /** @property comments null when nobody can write any */
    class Loaded(val post: PostItem, val comments: CommentLists?)
    data class State(val loaded: Loaded? = null, val error: Exception? = null)

    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()

    private val places = HashMap<Any, ListPlace>()

    init {
        load()
    }

    /** Where a list was left while the replies to a comment cover it. */
    fun place(list: Any): ListPlace = places.getOrPut(list) { ListPlace() }

    fun load() {
        _state.value = State()
        viewModelScope.launch {
            _state.value = try {
                val details = container.youTube.post(route.id, route.channelId)
                val post = withContext(Dispatchers.Default) { PostItem(details.post) }
                State(Loaded(post, details.comments?.let { CommentLists(viewModelScope, details.post.url, it) }))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                State(error = e)
            }
        }
    }
}

/** One post of a channel with its comments. */
@Composable
fun PostScreen(route: PostRoute) {
    val container = LocalContainer.current
    val actions = LocalActions.current
    val model = viewModel { PostViewModel(container, route) }
    val state by model.state.collectAsStateWithLifecycle()
    val loaded = state.loaded
    val replies = loaded?.comments?.replies

    Column {
        if (replies == null) {
            ScreenBar(stringResource(R.string.post)) {
                loaded?.post?.post?.channel?.id?.takeIf(String::isNotEmpty)?.let { channel ->
                    RoundIconButton(Icons.Outlined.AccountCircle, stringResource(R.string.go_to_channel), { actions.openChannel(channel) })
                }
            }
        } else {
            ScreenBar(stringResource(R.string.watch_replies), loaded.comments::closeReplies)
        }
        CompositionLocalProvider(LocalUriHandler provides rememberTextLinks()) {
            // Long lines are hard to read on a wide screen.
            Box(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 640.dp)) {
                when {
                    replies != null -> key(replies) { ReplyList(loaded.comments, replies, model.place(replies)) }
                    loaded != null -> PostWithComments(loaded, model)
                    else -> Box(Modifier.startsFocus()) { state.error?.let { LoadFailed(it, model::load, onLeave = actions.back) } ?: LoadingBox() }
                }
            }
        }
    }
}

@Composable
private fun PostWithComments(loaded: PostViewModel.Loaded, model: PostViewModel) {
    val settings by LocalContainer.current.settings.settings.collectAsStateWithLifecycle()
    val comments = loaded.comments.takeIf { !settings.hideComments }
    val list = rememberListState(model.place("post"))
    val shown = comments?.let { rememberShownComments(it, list) }
    LazyColumn(Modifier.fillMaxSize().imePadding(), list, contentPadding = PaddingValues(bottom = 24.dp)) {
        item("post", contentType = "post") {
            PostCard(loaded.post, Modifier.startsFocus(shown?.start == null))
        }
        when {
            settings.hideComments -> Unit
            comments == null || shown == null -> item("off") { MessageBox(stringResource(R.string.post_comments_off)) }
            else -> {
                item("tools", contentType = "tools") {
                    Column {
                        CommentsTitle(comments, canSearch = shown.state.items.isNotEmpty())
                        CommentTools(comments, shown.state.items.size)
                    }
                }
                commentRows(comments, shown)
            }
        }
    }
}

@Composable
private fun CommentsTitle(comments: CommentLists, canSearch: Boolean) {
    Row(Modifier.heightIn(min = 48.dp).padding(start = ScreenPadding, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.comments), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) { if (comments.count >= 0) MetaLine(formatCount(comments.count)) }
        if (canSearch) CommentSearchButton(comments)
    }
}
