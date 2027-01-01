package io.github.heartsantor.mytube.ui.shorts

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.player.VideoDetails
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.components.Avatar
import io.github.heartsantor.mytube.ui.components.SubscribeButton
import io.github.heartsantor.mytube.ui.components.focusFrame

/** The channel and the title. In the feed they are often missing and come with the video. */
@Composable
internal fun ShortsInfo(video: Video, details: VideoDetails?, beside: Boolean, focus: ShortsFocus, modifier: Modifier = Modifier) {
    val isTv = LocalIsTv.current
    Column(
        modifier
            .padding(start = 12.dp, bottom = 24.dp)
            .onKeyEvent { event ->
                (event.key == Key.DirectionRight && event.type == KeyEventType.KeyDown).also { if (it) focus.picture.request() }
            }
            .verticalFocusGroup(),
        Arrangement.spacedBy(4.dp),
    ) {
        if (video.channelId.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
                maxItemsInEachRow = if (beside) 1 else 2,
            ) {
                ChannelLink(video, Modifier.focusRequester(focus.channel))
                SubscribeButton(Channel(video.channelId, video.channelName, video.channelAvatar, details?.channelSubscribers ?: -1, details?.channelVerified ?: false))
            }
        }
        if (video.title.isNotEmpty()) {
            var whole by remember(video.id) { mutableStateOf(false) }
            Text(
                video.title,
                // With a remote there is nothing to open, so more of it is shown from the start.
                (if (isTv) Modifier else Modifier.clip(RoundedCornerShape(6.dp)).clickable { whole = !whole })
                    .animateContentSize().padding(vertical = 4.dp),
                style = MaterialTheme.typography.bodyMedium.onPicture(),
                maxLines = if (whole) 12 else if (isTv) 5 else 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ChannelLink(video: Video, modifier: Modifier) {
    val openChannel = LocalActions.current.openChannel
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(24.dp)
    Row(
        modifier.focusFrame(interaction, shape).clip(shape)
            .clickable(interaction, ripple(), role = Role.Button, onClickLabel = stringResource(R.string.go_to_channel)) { openChannel(video.channelId) }
            .heightIn(min = 48.dp).padding(end = 8.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        Avatar(video.channelAvatar, 36.dp, name = video.channelName)
        Text(
            video.channelName, Modifier.widthIn(max = 180.dp),
            style = MaterialTheme.typography.titleSmall.onPicture(), fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}
