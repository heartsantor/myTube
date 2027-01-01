package io.github.heartsantor.mytube.ui.player

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.PlaylistAddCheck
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.local.MomentEntity
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.player.PlaybackState
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.components.ActionPill
import io.github.heartsantor.mytube.ui.components.AppSheet
import io.github.heartsantor.mytube.ui.components.CheckRow
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.HideRows
import io.github.heartsantor.mytube.ui.components.IncognitoIcon
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.TextDialog
import io.github.heartsantor.mytube.ui.components.WhileIncognito
import io.github.heartsantor.mytube.ui.components.browserIntent
import io.github.heartsantor.mytube.ui.components.shareLink
import io.github.heartsantor.mytube.ui.formatCount
import io.github.heartsantor.mytube.ui.formatMillis
import kotlinx.coroutines.flow.first

/** With the second of the video at which the button was pressed. */
private sealed interface WatchSheet {
    class Share(val positionMs: Long) : WatchSheet
    class Moment(val positionMs: Long) : WatchSheet
    data object Hide : WatchSheet
}

/** What can be done with the video, most used first. */
@Composable
internal fun ActionRow(state: PlaybackState, settings: Settings, clock: PlayerClock, modifier: Modifier = Modifier) {
    val video = state.video ?: return
    val container = LocalContainer.current
    val actions = LocalActions.current
    val playlists by remember(video.id) { container.library.playlistsContaining(video.id) }.collectAsStateWithLifecycle(emptySet())
    val dislikes = if (settings.showDislikes) rememberLoaded(video.id) { container.votes.votes(video.id) }?.dislikes else null
    val likes = state.details?.likes?.takeIf { it > 0 }
    var sheet by remember(video.id) { mutableStateOf<WatchSheet?>(null) }

    Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp)) {
        WhileIncognito { onClick -> ActionPill(stringResource(R.string.incognito), IncognitoIcon, onClick, active = true) }
        LikeButtons(video, likes = likes?.let { formatCount(it) }, dislikes = dislikes?.let { formatCount(it) })
        ActionPill(stringResource(R.string.share), Icons.Outlined.Share, { sheet = WatchSheet.Share(clock.positionMs) })
        val isSaved = playlists.isNotEmpty()
        ActionPill(
            stringResource(if (isSaved) R.string.saved else R.string.save),
            if (isSaved) Icons.AutoMirrored.Filled.PlaylistAddCheck else Icons.AutoMirrored.Outlined.PlaylistAdd,
            { if (isSaved) actions.choosePlaylist(video) else actions.save(video) },
            active = isSaved,
        )
        ActionPill(
            stringResource(R.string.watch_listen),
            Icons.Outlined.Headphones,
            { container.playback.setAudioOnly(!state.audioOnly) },
            active = state.audioOnly,
        )
        if (!video.isLive) ActionPill(stringResource(R.string.watch_moment), Icons.Outlined.BookmarkAdd, { sheet = WatchSheet.Moment(clock.positionMs) })
        ActionPill(stringResource(R.string.watch_hide), Icons.Outlined.VisibilityOff, { sheet = WatchSheet.Hide })
    }
    when (val open = sheet) {
        is WatchSheet.Share -> ShareSheet(video, open.positionMs) { sheet = null }
        is WatchSheet.Moment -> MomentSheet(video, open.positionMs) { sheet = null }
        WatchSheet.Hide -> HideSheet(video) { sheet = null }
        null -> Unit
    }
}

@Composable
private fun ShareSheet(video: Video, positionMs: Long, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val copy = rememberCopy()
    var fromHere by remember { mutableStateOf(false) }
    val url = if (fromHere) "${video.url}&t=${positionMs / 1000}s" else video.url
    AppSheet(onDismiss, stringResource(R.string.share)) {
        // The place in a stream that is still running means nothing to somebody who opens it later.
        if (!video.isLive && positionMs >= 1000) {
            CheckRow(stringResource(R.string.watch_share_from, formatMillis(positionMs)), fromHere, { fromHere = !fromHere })
        }
        ChoiceRow(stringResource(R.string.watch_copy_link), { onDismiss(); copy(url) }, icon = Icons.Outlined.ContentCopy, detail = url)
        ChoiceRow(stringResource(R.string.watch_other_apps), { onDismiss(); shareLink(context, video.title, url) }, icon = Icons.Outlined.Apps)
        val browser = remember(url) { browserIntent(context, url) }
        if (browser != null) {
            ChoiceRow(
                stringResource(R.string.open_in_browser),
                { onDismiss(); runCatching { context.startActivity(browser) } },
                icon = Icons.AutoMirrored.Filled.OpenInNew,
            )
        }
    }
}

/** Keeps a second of the video, and leads back to those kept before. */
@Composable
private fun MomentSheet(video: Video, positionMs: Long, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val earlier by remember(video.id) { container.moments.of(video.id) }.collectAsStateWithLifecycle(emptyList())
    var writing by remember { mutableStateOf(false) }
    val time = formatMillis(positionMs)
    val undo = stringResource(R.string.undo)

    fun save(note: String) {
        onDismiss()
        container.launch {
            val before = moments.of(video.id).first().mapTo(HashSet()) { it.id }
            moments.add(video, positionMs, note)
            messages.show(resources.getString(R.string.watch_moment_saved, time), undo) {
                container.launch { moments.of(video.id).first().filter { it.id !in before && it.positionMs == positionMs }.forEach { moments.remove(it.id) } }
            }
        }
    }

    fun remove(moment: MomentEntity) {
        // The sheet would cover the way to undo it.
        onDismiss()
        container.launch { moments.remove(moment.id) }
        messages.show(resources.getString(R.string.moment_deleted), undo) { container.launch { moments.update(moment) } }
    }

    if (writing) {
        return TextDialog(
            stringResource(R.string.watch_moment_at, time),
            stringResource(R.string.note),
            allowEmpty = true,
            onDismiss = { writing = false },
            onConfirm = ::save,
        )
    }
    AppSheet(onDismiss, stringResource(R.string.watch_moment_at, time)) {
        ChoiceRow(stringResource(R.string.watch_moment_save), { save("") }, icon = Icons.Outlined.BookmarkAdd)
        ChoiceRow(stringResource(R.string.watch_moment_save_note), { writing = true }, icon = Icons.Outlined.EditNote)
        if (earlier.isNotEmpty()) {
            Text(
                stringResource(R.string.watch_moments_before),
                Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            earlier.forEach { moment ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ChoiceRow(
                        formatMillis(moment.positionMs),
                        { onDismiss(); container.playback.player.seekTo(moment.positionMs) },
                        Modifier.weight(1f),
                        detail = moment.note.ifEmpty { null },
                    )
                    IconButton({ remove(moment) }) { Icon(Icons.Outlined.Delete, stringResource(R.string.delete)) }
                }
            }
        }
    }
}

/** Keeps the video or its channel out of every list. */
@Composable
private fun HideSheet(video: Video, onDismiss: () -> Unit) {
    AppSheet(onDismiss, stringResource(R.string.watch_hide_about)) { HideRows(video, onDismiss) }
}
