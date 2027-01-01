package io.github.heartsantor.mytube.ui.components

import android.content.Context
import android.content.Intent
import android.content.res.Resources
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.QueuePlayNext
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Radio
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.local.PlaylistEntity
import io.github.heartsantor.mytube.data.local.PlaylistSummary
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.MenuEntry

/**
 * Everything that can be done with a video without opening it.
 *
 * @param extras what only the list can do that the video is in
 * @param own in a list of the user's own. What keeps a video out of suggestions would change nothing there.
 */
@Composable
fun VideoMenu(video: Video, extras: List<MenuEntry>, own: Boolean = false, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val actions = LocalActions.current
    val messages = LocalMessages.current
    val context = LocalContext.current
    val resources = LocalResources.current

    val isTv = LocalIsTv.current
    LaunchedEffect(Unit) { if (isTv) container.settings.update { it.copy(knowsVideoMenu = true) } }

    fun done(action: () -> Unit): () -> Unit = {
        onDismiss()
        action()
    }
    AppSheet(onDismiss) {
        ChoiceRow(
            stringResource(R.string.play_next),
            done {
                container.playback.playNext(video)
                messages.show(resources.getString(R.string.plays_next))
            },
            icon = Icons.Filled.QueuePlayNext,
        )
        ChoiceRow(
            stringResource(R.string.add_to_queue),
            done {
                container.playback.addToQueue(video)
                messages.show(resources.getString(R.string.added_to_queue))
            },
            icon = Icons.AutoMirrored.Filled.QueueMusic,
        )
        if (!video.isShort && !video.isLive && !video.isUpcoming) {
            ChoiceRow(stringResource(R.string.start_mix), done { actions.startMix(video) }, icon = Icons.Outlined.Radio)
        }
        SaveRow(done { actions.save(video) })
        ChoiceRow(stringResource(R.string.add_to_playlist), done { actions.choosePlaylist(video) }, icon = Icons.AutoMirrored.Filled.PlaylistAdd)
        extras.forEach { ChoiceRow(it.label, done(it.onClick), icon = it.icon) }
        // Televisions have no apps to share with.
        if (!isTv) {
            ChoiceRow(stringResource(R.string.share), done { shareLink(context, video.title, video.url) }, icon = Icons.Outlined.Share)
        }
        if (video.channelId.isNotEmpty()) {
            ChoiceRow(stringResource(R.string.go_to_channel), done { actions.openChannel(video.channelId) }, icon = Icons.Outlined.AccountCircle)
        }
        if (!own) HideRows(video, onDismiss)
    }
}

/**
 * The two ways to keep a video out of every list.
 *
 * @param onChosen closes the menu these rows are in
 */
@Composable
fun HideRows(video: Video, onChosen: () -> Unit) {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val hideChannel = rememberChannelHiding()
    ChoiceRow(
        stringResource(R.string.not_interested),
        {
            onChosen()
            container.launch { reactions.setNotInterested(video, true) }
            messages.show(resources.getString(R.string.video_hidden), resources.getString(R.string.undo)) {
                container.launch { reactions.setNotInterested(video, false) }
            }
        },
        icon = Icons.Outlined.VisibilityOff,
    )
    if (video.channelId.isNotEmpty()) {
        ChoiceRow(
            stringResource(R.string.hide_channel),
            {
                onChosen()
                hideChannel(video.channelId, video.channelName, true)
            },
            icon = Icons.Outlined.Block,
        )
    }
}

/** Hides a channel everywhere or shows it again, and offers to take that back. */
@Composable
fun rememberChannelHiding(): (id: String, name: String, hide: Boolean) -> Unit {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    return { id, name, hide ->
        fun set(hidden: Boolean) = container.launch { if (hidden) library.hideChannel(id, name) else library.unhideChannel(id) }
        set(hide)
        val text = resources.getString(if (hide) R.string.channel_hidden else R.string.shown_again, name)
        messages.show(text, resources.getString(R.string.undo)) { set(!hide) }
    }
}

/** Ticks show where the video already is; tapping adds or removes it at once. */
@Composable
fun PlaylistPicker(video: Video, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val playlists by container.library.playlists.collectAsStateWithLifecycle(emptyList())
    val containing by remember(video.id) { container.library.playlistsContaining(video.id) }.collectAsStateWithLifecycle(emptySet())
    var creating by remember { mutableStateOf(false) }

    if (creating) {
        TextDialog(stringResource(R.string.new_playlist), stringResource(R.string.playlist_name), onDismiss = { creating = false }) { name ->
            container.launch { library.addToPlaylist(library.createPlaylist(name), listOf(video)) }
        }
    }
    AppSheet(onDismiss, stringResource(R.string.save_video_to)) {
        ChoiceRow(stringResource(R.string.new_playlist), { creating = true }, icon = Icons.Filled.Add)
        // Lists in use come first, but "Watch later" keeps its place at the top.
        playlists.sortedWith(compareBy<PlaylistSummary> { it.id != PlaylistEntity.WATCH_LATER_ID }.thenByDescending { it.usedAt }).forEach { playlist ->
            val inside = playlist.id in containing
            CheckRow(playlistName(playlist), inside, {
                container.launch {
                    if (inside) library.removeFromPlaylist(playlist.id, video.id) else library.addToPlaylist(playlist.id, listOf(video))
                }
            })
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f).width(1.dp))
            PrimaryButton(stringResource(R.string.done), onDismiss)
        }
    }
}

/** Saves without asking, and therefore says where to. */
@Composable
fun SaveRow(onClick: () -> Unit) {
    val library = LocalContainer.current.library
    val playlist by remember(library) { library.lastUsedPlaylist }.collectAsStateWithLifecycle(null)
    val name = playlist?.let { playlistName(it) } ?: stringResource(R.string.watch_later)
    ChoiceRow(stringResource(R.string.save_to, name), onClick, icon = Icons.Outlined.BookmarkAdd)
}

@Composable
fun playlistName(playlist: PlaylistSummary): String = LocalResources.current.nameOf(playlist)

fun Resources.nameOf(playlist: PlaylistSummary): String = when (playlist.id) {
    PlaylistEntity.WATCH_LATER_ID -> getString(R.string.watch_later)
    PlaylistEntity.FAVORITES_ID -> getString(R.string.favorites)
    else -> playlist.name
}

fun shareLink(context: Context, title: String, url: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, title)
        .putExtra(Intent.EXTRA_TEXT, url)
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
