package io.github.heartsantor.mytube.ui.components

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QueuePlayNext
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.local.PlaylistEntity
import io.github.heartsantor.mytube.data.local.PlaylistSummary
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.MenuEntry
import kotlinx.coroutines.launch

/** A dialog with a title and a list of choices that works by touch and with a remote. */
@Composable
fun ListDialog(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismiss) {
        Surface(
            Modifier.widthIn(max = 420.dp),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(Modifier.padding(vertical = 16.dp)) {
                Text(
                    title,
                    Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                    content = content,
                )
            }
        }
    }
}

@Composable
fun ChoiceRow(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    selected: Boolean = false,
    detail: String? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier
            .fillMaxWidth()
            .focusFrame(interaction, shape)
            .clip(shape)
            .clickable(interaction, ripple(), onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        if (icon != null) Icon(icon, null, Modifier.padding(end = 16.dp).size(22.dp), tint = tint)
        Column(Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.bodyLarge, color = tint)
            if (detail != null) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (selected) Icon(Icons.Filled.Check, null, Modifier.size(20.dp), tint = tint)
    }
}

@Composable
fun ConfirmDialog(text: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(text) },
        confirmButton = {
            TextButton({ onConfirm(); onDismiss() }) { Text(confirm) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun TextDialog(
    title: String,
    label: String,
    initial: String = "",
    allowEmpty: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(value, { value = it }, Modifier.focusRequester(focus), label = { Text(label) }, singleLine = true)
        },
        confirmButton = {
            TextButton({ onConfirm(value.trim()); onDismiss() }, enabled = allowEmpty || value.isNotBlank()) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun VideoMenu(video: Video, extra: MenuEntry?, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val actions = LocalActions.current
    val context = LocalContext.current
    val playing by container.playback.state.collectAsStateWithLifecycle()
    var choosePlaylist by remember { mutableStateOf(false) }

    if (choosePlaylist) return PlaylistPicker(video, onDismiss)

    fun done(action: () -> Unit): () -> Unit = {
        action()
        onDismiss()
    }
    ListDialog(video.title, onDismiss) {
        if (playing.video != null) {
            ChoiceRow(stringResource(R.string.play_next), done { container.playback.playNext(video) }, icon = Icons.Filled.QueuePlayNext)
            ChoiceRow(stringResource(R.string.add_to_queue), done { container.playback.addToQueue(video) }, icon = Icons.AutoMirrored.Filled.QueueMusic)
        }
        ChoiceRow(
            stringResource(R.string.watch_later),
            // The menu closes right away, so the work must not be tied to its own scope.
            done { container.launch { library.addToPlaylist(PlaylistEntity.WATCH_LATER_ID, listOf(video)) } },
            icon = Icons.Filled.WatchLater,
        )
        ChoiceRow(stringResource(R.string.add_to_playlist), { choosePlaylist = true }, icon = Icons.AutoMirrored.Filled.PlaylistAdd)
        if (video.channelId.isNotEmpty()) {
            ChoiceRow(stringResource(R.string.go_to_channel), done { actions.openChannel(video.channelId) }, icon = Icons.Filled.Person)
        }
        ChoiceRow(stringResource(R.string.share), done { shareLink(context, video.title, video.url) }, icon = Icons.Filled.Share)
        if (video.channelId.isNotEmpty()) {
            ChoiceRow(
                stringResource(R.string.hide_channel),
                done { container.launch { library.hideChannel(video.channelId, video.channelName) } },
                icon = Icons.Filled.Block,
            )
        }
        if (extra != null) ChoiceRow(extra.label, done(extra.onClick), icon = Icons.Filled.Delete)
    }
}

@Composable
fun PlaylistPicker(video: Video, onDismiss: () -> Unit) {
    val library = LocalContainer.current.library
    val scope = rememberCoroutineScope()
    val playlists by library.playlists.collectAsStateWithLifecycle(emptyList())
    val containing by remember(video.id) { library.playlistsContaining(video.id) }.collectAsStateWithLifecycle(emptySet())
    var creating by remember { mutableStateOf(false) }

    if (creating) {
        TextDialog(stringResource(R.string.new_playlist), stringResource(R.string.playlist_name), onDismiss = { creating = false }) {
            scope.launch { library.addToPlaylist(library.createPlaylist(it), listOf(video)) }
        }
    }
    ListDialog(stringResource(R.string.add_to_playlist), onDismiss) {
        playlists.forEach { playlist ->
            val inside = playlist.id in containing
            ChoiceRow(playlistName(playlist), selected = inside, onClick = {
                scope.launch {
                    if (inside) library.removeFromPlaylist(playlist.id, video.id)
                    else library.addToPlaylist(playlist.id, listOf(video))
                }
            })
        }
        ChoiceRow(stringResource(R.string.new_playlist), { creating = true }, icon = Icons.Filled.Add)
    }
}

@Composable
fun playlistName(playlist: PlaylistSummary): String = when (playlist.id) {
    PlaylistEntity.WATCH_LATER_ID -> stringResource(R.string.watch_later)
    PlaylistEntity.FAVORITES_ID -> stringResource(R.string.favorites)
    else -> playlist.name
}

fun shareLink(context: Context, title: String, url: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, title)
        .putExtra(Intent.EXTRA_TEXT, url)
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
