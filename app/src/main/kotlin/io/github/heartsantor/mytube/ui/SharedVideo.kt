package io.github.heartsantor.mytube.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueuePlayNext
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.YouTubeIds
import io.github.heartsantor.mytube.ui.components.AppSheet
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.SaveRow

/** Asks what to do with a video another app has shared. Something else may be playing, so it does not just start. */
@Composable
fun SharedVideoSheet(link: YouTubeIds.Link.Video, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val actions = LocalActions.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val video by produceState(
        Video(link.id, "", thumbnail = YouTubeIds.pictureUrl(link.id), isShort = link.isShort), link,
    ) { value = container.library.describe(value) }

    /** The title is stored along with the video, so this waits for it. */
    fun withTitle(action: suspend (Video) -> Unit): () -> Unit = {
        onDismiss()
        container.launch { action(library.describe(video)) }
    }
    AppSheet(onDismiss) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            Arrangement.spacedBy(12.dp),
            Alignment.CenterVertically,
        ) {
            AsyncImage(
                video.thumbnail, contentDescription = null,
                Modifier.width(120.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                contentScale = ContentScale.Crop,
            )
            Column(Modifier.weight(1f)) {
                // Two lines from the start, so that nothing moves away under the finger.
                Text(
                    video.title,
                    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface,
                    minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    video.channelName,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        ChoiceRow(stringResource(R.string.play), { onDismiss(); actions.openLink(link) }, icon = Icons.Filled.PlayArrow)
        ChoiceRow(
            stringResource(R.string.play_next),
            withTitle {
                container.playback.playNext(it)
                messages.show(resources.getString(R.string.plays_next))
            },
            icon = Icons.Filled.QueuePlayNext,
        )
        ChoiceRow(
            stringResource(R.string.add_to_queue),
            withTitle {
                container.playback.addToQueue(it)
                messages.show(resources.getString(R.string.added_to_queue))
            },
            icon = Icons.AutoMirrored.Filled.QueueMusic,
        )
        SaveRow(withTitle { actions.save(it) })
        ChoiceRow(stringResource(R.string.add_to_playlist), withTitle { actions.choosePlaylist(it) }, icon = Icons.AutoMirrored.Filled.PlaylistAdd)
    }
}
