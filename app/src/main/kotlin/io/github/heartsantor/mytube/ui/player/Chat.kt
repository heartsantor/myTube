package io.github.heartsantor.mytube.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImage
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.model.ChatMessage
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.components.AppSheet
import io.github.heartsantor.mytube.ui.components.Avatar
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.FilterPill
import io.github.heartsantor.mytube.ui.components.LoadingBox
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.PrimaryButton
import io.github.heartsantor.mytube.ui.components.TonalButton
import io.github.heartsantor.mytube.ui.components.cardClickable
import io.github.heartsantor.mytube.ui.components.startsFocus
import io.github.heartsantor.mytube.ui.components.withLinkColor
import kotlinx.coroutines.launch

/** @param read keeps [chat] up to date from [token] on; it only runs while the panel can be seen */
@Composable
internal fun ColumnScope.ChatPanel(frame: PanelFrame, chat: ChatFeed, title: String, token: String, read: suspend (token: String) -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var attempt by remember { mutableIntStateOf(0) }
    var all by rememberSaveable(token) { mutableStateOf(false) }
    val start = chat.allMessages.takeIf { all } ?: token
    // The chat with every message gives a new address for itself, which is no reason to begin again.
    val begin by rememberUpdatedState(start)
    LaunchedEffect(chat, token, all, attempt) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { read(begin) } }

    // Read from the bottom, where new messages arrive.
    val newestFirst = chat.messages.asReversed()
    val newest = newestFirst.firstOrNull()?.message?.id
    val list = rememberLazyListState()
    val atBottom by remember { derivedStateOf { list.firstVisibleItemIndex == 0 } }
    var lastSeen by remember { mutableStateOf(newest) }
    DisposableEffect(newest, atBottom) {
        // Without this the list would stay at the message that was the newest before.
        if (atBottom) {
            list.requestScrollToItem(0)
            lastSeen = newest
        }
        onDispose {}
    }

    PanelHeader(frame, title)
    if (chat.allMessages != null) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), Arrangement.spacedBy(8.dp)) {
            listOf(false to R.string.chat_top, true to R.string.chat_all).forEach { (value, name) ->
                FilterPill(stringResource(name), all == value, {
                    if (all != value) {
                        chat.clear()
                        all = value
                    }
                })
            }
        }
    }
    Box(Modifier.weight(1f)) {
        when {
            newest != null -> Messages(newestFirst, list)
            chat.status == ChatFeed.Status.LOADING -> LoadingBox()
            chat.status == ChatFeed.Status.READY -> MessageBox(stringResource(R.string.watch_chat_quiet))
        }
        if (!atBottom && newest != lastSeen) NewMessages(list, Modifier.align(Alignment.BottomCenter).padding(8.dp))
    }
    when (chat.status) {
        ChatFeed.Status.OVER -> ChatNote(stringResource(R.string.watch_chat_over))
        ChatFeed.Status.FAILED -> ChatNote(stringResource(R.string.watch_chat_lost)) { attempt++ }
        else -> Unit
    }
}

@Composable
private fun NewMessages(list: LazyListState, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    PrimaryButton(stringResource(R.string.watch_new_messages), { scope.launch { list.animateScrollToItem(0) } }, modifier, Icons.Filled.ArrowDownward)
}

@Composable
private fun ChatNote(text: String, onRetry: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (onRetry != null) TonalButton(stringResource(R.string.try_again), onRetry)
    }
}

@Composable
private fun Messages(newestFirst: List<ChatItem>, list: LazyListState) {
    var menuFor by remember { mutableStateOf<ChatItem?>(null) }
    menuFor?.let { ChatMenu(it) { menuFor = null } }
    // A remote on the newest message goes on to the next one. Otherwise it would slide out of sight.
    val newest = newestFirst.first()
    val newestFocus = remember { FocusRequester() }
    var readsAlong by remember { mutableStateOf(false) }
    LaunchedEffect(newest.message.id) {
        withFrameNanos { }
        if (readsAlong) newestFocus.requestFocus()
    }
    LazyColumn(
        Modifier.fillMaxSize().onFocusChanged { if (!it.hasFocus) readsAlong = false },
        list,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
        reverseLayout = true,
    ) {
        items(newestFirst, key = { it.message.id }, contentType = { it.message.kind }) { item ->
            val modifier = Modifier.startsFocus(item === newest)
                .then(if (item === newest) Modifier.focusRequester(newestFocus) else Modifier)
                .onFocusChanged { if (it.hasFocus) readsAlong = item === newest }
                .fillMaxWidth().cardClickable(RoundedCornerShape(8.dp), onLongClick = { menuFor = item }) { menuFor = item }
            if (item.message.kind == ChatMessage.Kind.TEXT) TextMessage(item, modifier) else Highlighted(item, modifier)
        }
    }
}

@Composable
private fun TextMessage(item: ChatItem, modifier: Modifier) {
    val message = item.message
    Row(modifier.padding(horizontal = 8.dp, vertical = 6.dp), Arrangement.spacedBy(12.dp)) {
        Avatar(message.authorAvatar, 24.dp, name = message.author.removePrefix("@"))
        Column(Modifier.weight(1f)) {
            ChatAuthor(message, MaterialTheme.colorScheme.onSurfaceVariant)
            Text(item.text.withLinkColor(), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ChatAuthor(message: ChatMessage, color: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            message.author,
            Modifier.weight(1f, fill = false).then(
                if (!message.byOwner) Modifier
                else Modifier.background(MaterialTheme.colorScheme.surfaceVariant, CircleShape).padding(horizontal = 8.dp, vertical = 2.dp),
            ),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (message.byOwner) FontWeight.Bold else null,
            color = if (message.byOwner) MaterialTheme.colorScheme.onSurface else color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (message.verified) AuthorMark(Icons.Filled.CheckCircle, stringResource(R.string.verified), color)
        if (message.byModerator) AuthorMark(Icons.Filled.Shield, stringResource(R.string.watch_moderator), color)
        if (message.byMember) AuthorMark(Icons.Filled.Star, stringResource(R.string.watch_member), color)
    }
}

@Composable
private fun AuthorMark(icon: ImageVector, label: String, color: Color) = Icon(icon, label, Modifier.size(12.dp), color)

/** Somebody has paid for this message or has become a member. */
@Composable
private fun Highlighted(item: ChatItem, modifier: Modifier) {
    val message = item.message
    val background = message.color?.let(::Color) ?: MEMBER_GREEN
    val content = if (background.luminance() > 0.4f) Color.Black else Color.White
    Row(
        Modifier.padding(vertical = 4.dp).then(modifier).background(background).padding(12.dp),
        Arrangement.spacedBy(12.dp),
    ) {
        Avatar(message.authorAvatar, 32.dp, name = message.author.removePrefix("@"))
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    message.author,
                    Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.labelMedium,
                    color = content.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (message.amount != null) Text(message.amount, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = content, maxLines = 1)
            }
            if (item.text.isNotEmpty()) Text(item.text, style = MaterialTheme.typography.bodyMedium, color = content)
        }
        if (message.image != null) AsyncImage(message.image, null, Modifier.size(64.dp))
    }
}

@Composable
private fun ChatMenu(item: ChatItem, onDismiss: () -> Unit) {
    val actions = LocalActions.current
    val copy = rememberCopy()
    AppSheet(onDismiss, item.message.author) {
        if (!LocalIsTv.current && item.text.isNotEmpty()) {
            ChoiceRow(stringResource(R.string.watch_copy_text), { onDismiss(); copy(item.text.text) }, icon = Icons.Outlined.ContentCopy)
        }
        if (item.message.authorId.isNotEmpty()) {
            ChoiceRow(stringResource(R.string.go_to_channel), { onDismiss(); actions.openChannel(item.message.authorId) }, icon = Icons.Outlined.AccountCircle)
        }
    }
}

private val MEMBER_GREEN = Color(0xFF0F7B3F)
