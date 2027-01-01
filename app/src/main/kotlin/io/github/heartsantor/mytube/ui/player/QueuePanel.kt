package io.github.heartsantor.mytube.ui.player

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.player.PlaybackState
import io.github.heartsantor.mytube.player.RepeatMode
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.components.ActionPill
import io.github.heartsantor.mytube.ui.components.AppSheet
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.SaveRow
import io.github.heartsantor.mytube.ui.components.SwipeToRemove
import io.github.heartsantor.mytube.ui.components.VideoRow
import io.github.heartsantor.mytube.ui.components.focusFrame
import io.github.heartsantor.mytube.ui.components.shareLink
import io.github.heartsantor.mytube.ui.components.startsFocus
import io.github.heartsantor.mytube.ui.playlist.DragHandle
import io.github.heartsantor.mytube.ui.playlist.PlaylistChooser
import io.github.heartsantor.mytube.ui.playlist.rememberReorderState
import io.github.heartsantor.mytube.ui.playlist.reorderable

@Composable
internal fun QueuePanel(frame: PanelFrame, state: PlaybackState, page: VideoPage) {
    val container = LocalContainer.current
    val playback = container.playback
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val progress by container.library.progress.collectAsStateWithLifecycle()
    val isTv = LocalIsTv.current
    val queue = state.queue
    val keys = remember(queue) { queueKeys(queue) }
    // Differs from the queue only while a row is being dragged.
    var order by remember(queue) { mutableStateOf(keys) }
    var dragged by remember { mutableStateOf<String?>(null) }
    var menuFor by remember { mutableStateOf<String?>(null) }

    fun undoable(text: Int) = messages.show(resources.getString(text), resources.getString(R.string.undo)) { playback.undoQueueChange() }

    fun move(from: Int, to: Int) {
        if (from == to) return
        playback.moveInQueue(from, to)
        undoable(R.string.moved)
    }

    fun remove(key: String) {
        // An entry can still be on its way out when the queue has already changed.
        val index = keys.indexOf(key)
        if (index < 0) return
        playback.removeFromQueue(index)
        undoable(R.string.watch_queue_removed)
    }

    val list = rememberListState(page.place(Panel.QUEUE, start = (state.queueIndex - 1).coerceAtLeast(0)))
    val reorder = rememberReorderState(
        list,
        onMove = { from, to ->
            order = order.moved(from as String, to as String)
            dragged = from
        },
        onDrop = {
            dragged?.let { move(keys.indexOf(it), order.indexOf(it)) }
            dragged = null
        },
    )

    menuFor?.let { key ->
        val index = keys.indexOf(key)
        if (index >= 0) QueueMenu(queue[index], index, queue.lastIndex, ::move, { remove(key) }) { menuFor = null }
    }

    PanelHeader(frame, stringResource(R.string.queue), stringResource(R.string.watch_queue_position, state.queueIndex + 1, queue.size))
    AutoplayRow()
    QueueActions(queue, state.repeatMode, ::undoable)
    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 24.dp)) {
        itemsIndexed(order, key = { _, key -> key }, contentType = { _, _ -> "video" }) { _, key ->
            val index = keys.indexOf(key)
            val video = queue.getOrNull(index) ?: return@itemsIndexed
            val isCurrent = index == state.queueIndex
            SwipeToRemove(
                { remove(key) },
                // The dragged row follows the finger, all others slide to their new places.
                if (reorder.dragged == key) Modifier.reorderable(reorder) else Modifier.animateItem(),
                enabled = queue.size > 1 && reorder.dragged == null,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!isTv && queue.size > 1) DragHandle(reorder, key)
                    VideoRow(
                        video,
                        progress[video.id],
                        onClick = { playback.playFromQueue(index) },
                        onMenu = { menuFor = key },
                        Modifier.weight(1f).startsFocus(isCurrent),
                        highlighted = isCurrent,
                        pictureWidth = 120.dp,
                    )
                }
            }
        }
    }
}

@Composable
private fun AutoplayRow() {
    val container = LocalContainer.current
    val autoplay = container.settings.settings.collectAsStateWithLifecycle().value.autoplayNext
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp).focusFrame(interaction, shape)
            .toggleable(autoplay, interaction, ripple(), role = Role.Switch) { on -> container.launch { settings.update { it.copy(autoplayNext = on) } } }
            .heightIn(min = 52.dp).padding(horizontal = 12.dp),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.autoplay_next), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.watch_autoplay_about), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(autoplay, onCheckedChange = null)
    }
}

@Composable
private fun QueueActions(queue: List<Video>, repeatMode: RepeatMode, onChanged: (message: Int) -> Unit) {
    val container = LocalContainer.current
    val playback = container.playback
    val repeats = repeatMode == RepeatMode.ALL
    var saving by remember { mutableStateOf(false) }
    if (saving) PlaylistChooser(queue.distinctBy { it.id }, onDismiss = { saving = false }, onSaved = {})
    Row(
        Modifier.fillMaxWidth().focusGroup().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        Arrangement.spacedBy(8.dp),
    ) {
        if (queue.size > 2) {
            ActionPill(stringResource(R.string.shuffle), Icons.Filled.Shuffle, { playback.shuffleQueue(); onChanged(R.string.watch_queue_shuffled) })
        }
        if (queue.size > 1) {
            ActionPill(
                stringResource(R.string.repeat),
                Icons.Filled.Repeat,
                { playback.setRepeatMode(if (repeats) RepeatMode.OFF else RepeatMode.ALL) },
                active = repeats,
            )
        }
        ActionPill(stringResource(R.string.save), Icons.AutoMirrored.Filled.PlaylistAdd, { saving = true })
        if (queue.size > 1) {
            ActionPill(stringResource(R.string.clear), Icons.Filled.ClearAll, { playback.clearQueue(); onChanged(R.string.watch_queue_cleared) })
        }
    }
}

/** What can be done with an entry of the queue. With a remote this is also the way to move it. */
@Composable
private fun QueueMenu(video: Video, index: Int, last: Int, onMove: (from: Int, to: Int) -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit) {
    val actions = LocalActions.current
    val context = LocalContext.current
    fun done(action: () -> Unit): () -> Unit = {
        onDismiss()
        action()
    }
    AppSheet(onDismiss, video.title) {
        if (index > 0) ChoiceRow(stringResource(R.string.move_up), done { onMove(index, index - 1) }, icon = Icons.Filled.ArrowUpward)
        if (index < last) ChoiceRow(stringResource(R.string.move_down), done { onMove(index, index + 1) }, icon = Icons.Filled.ArrowDownward)
        if (last > 0) ChoiceRow(stringResource(R.string.watch_queue_remove), done(onRemove), icon = Icons.Outlined.RemoveCircleOutline)
        SaveRow(done { actions.save(video) })
        ChoiceRow(stringResource(R.string.add_to_playlist), done { actions.choosePlaylist(video) }, icon = Icons.AutoMirrored.Filled.PlaylistAdd)
        if (!LocalIsTv.current) {
            ChoiceRow(stringResource(R.string.share), done { shareLink(context, video.title, video.url) }, icon = Icons.Outlined.Share)
        }
        if (video.channelId.isNotEmpty()) {
            ChoiceRow(stringResource(R.string.go_to_channel), done { actions.openChannel(video.channelId) }, icon = Icons.Outlined.AccountCircle)
        }
    }
}
