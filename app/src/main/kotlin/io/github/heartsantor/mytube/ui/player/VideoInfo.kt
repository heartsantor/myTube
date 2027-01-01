package io.github.heartsantor.mytube.ui.player

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.player.PlaybackState
import io.github.heartsantor.mytube.player.VideoDetails
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.channel.SubscribeButton
import io.github.heartsantor.mytube.ui.components.Avatar
import io.github.heartsantor.mytube.ui.components.ChannelName
import io.github.heartsantor.mytube.ui.components.PlaylistPicker
import io.github.heartsantor.mytube.ui.components.SectionTitle
import io.github.heartsantor.mytube.ui.components.cardClickable
import io.github.heartsantor.mytube.ui.components.shareLink
import io.github.heartsantor.mytube.ui.formatCount
import kotlinx.coroutines.launch

/** Title, channel, actions and related videos below the picture in portrait. */
@Composable
fun VideoInfo(state: PlaybackState, ui: PlayerUi, modifier: Modifier = Modifier) {
    // Opened from a link, nothing but the ID is known until the page has loaded.
    val video = state.video?.takeIf { it.title.isNotEmpty() } ?: return
    LazyColumn(modifier.navigationBarsPadding(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)) {
        item("info") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(video.title, style = MaterialTheme.typography.titleLarge)
                Text(
                    listOfNotNull(
                        video.views.takeIf { it > 0 }?.let { stringResource(R.string.views, formatCount(it)) },
                        video.publishedText,
                        state.details?.likes?.takeIf { it > 0 }?.let { "👍 ${formatCount(it)}" },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ChannelRow(video, state.details)
                ActionRow(state, video, ui)
            }
        }
        if (state.details?.related?.isNotEmpty() == true) {
            item("relatedTitle") { SectionTitle(stringResource(R.string.related)) }
            relatedItems(state)
        }
    }
}

@Composable
private fun ChannelRow(video: Video, details: VideoDetails?) {
    if (video.channelId.isEmpty()) return
    val library = LocalContainer.current.library
    val actions = LocalActions.current
    val scope = rememberCoroutineScope()
    val subscribed by remember(video.channelId) { library.isSubscribed(video.channelId) }.collectAsStateWithLifecycle(false)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).cardClickable(RoundedCornerShape(12.dp)) { actions.openChannel(video.channelId) }.padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(video.channelAvatar, 42.dp)
            Column {
                ChannelName(video.channelName, details?.channelVerified == true)
                if (details != null && details.channelSubscribers > 0) {
                    Text(
                        stringResource(R.string.subscribers, formatCount(details.channelSubscribers)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        SubscribeButton(subscribed) {
            scope.launch {
                if (subscribed) library.unsubscribe(video.channelId)
                else library.subscribe(Channel(video.channelId, video.channelName, video.channelAvatar))
            }
        }
    }
}

@Composable
private fun ActionRow(state: PlaybackState, video: Video, ui: PlayerUi) {
    val context = LocalContext.current
    var choosePlaylist by remember { mutableStateOf(false) }
    if (choosePlaylist) PlaylistPicker(video) { choosePlaylist = false }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        Action(if (video.isLive) R.string.live_chat else R.string.comments, Icons.AutoMirrored.Filled.Chat) { ui.panel = Panel.COMMENTS }
        Action(R.string.description, Icons.Filled.Description) { ui.panel = Panel.DESCRIPTION }
        if (state.details?.chapters?.isNotEmpty() == true) {
            Action(R.string.chapters, Icons.AutoMirrored.Filled.List) { ui.panel = Panel.CHAPTERS }
        }
        if (state.queue.size > 1) Action(R.string.queue, Icons.AutoMirrored.Filled.PlaylistPlay) { ui.panel = Panel.QUEUE }
        Action(R.string.save, Icons.AutoMirrored.Filled.PlaylistAdd) { choosePlaylist = true }
        Action(R.string.share, Icons.Filled.Share) { shareLink(context, video.title, video.url) }
    }
}

@Composable
private fun Action(label: Int, icon: ImageVector, onClick: () -> Unit) =
    AssistChip(onClick, { Text(stringResource(label)) }, leadingIcon = { Icon(icon, null, Modifier.size(18.dp)) })
