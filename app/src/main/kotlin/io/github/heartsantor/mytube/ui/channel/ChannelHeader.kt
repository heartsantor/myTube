package io.github.heartsantor.mytube.ui.channel

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.remote.ChannelDetails
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.components.Avatar
import io.github.heartsantor.mytube.ui.components.CardShape
import io.github.heartsantor.mytube.ui.components.ChannelName
import io.github.heartsantor.mytube.ui.components.MetaLine
import io.github.heartsantor.mytube.ui.components.ScreenPadding
import io.github.heartsantor.mytube.ui.components.SubscribeButton
import io.github.heartsantor.mytube.ui.components.cardClickable
import io.github.heartsantor.mytube.ui.counted

/** Everything about the channel above its lists. Gray areas stand for what is not known yet. */
@Composable
fun ChannelHeader(known: Channel?, details: ChannelDetails?, onAbout: () -> Unit, modifier: Modifier = Modifier) {
    val isNarrow = !LocalIsTv.current && LocalConfiguration.current.screenWidthDp < 600
    val channel = details?.channel ?: known
    Column(modifier.fillMaxWidth().padding(horizontal = ScreenPadding, vertical = 4.dp)) {
        if (details == null || details.banner != null) Banner(details?.banner, if (isNarrow) 3.8f else 6.2f)
        Row(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Avatar(channel?.avatar, if (isNarrow) 72.dp else 88.dp, name = channel?.name.orEmpty())
            Column(Modifier.weight(1f)) {
                if (channel == null) Placeholder(180.dp, 22.dp)
                else ChannelName(channel.name, channel.verified, Modifier.semantics { heading() }, MaterialTheme.typography.titleLarge)
                if (details == null) Placeholder(140.dp, 12.dp) else Facts(details)
            }
            if (!isNarrow && channel != null) SubscribeButton(channel)
        }
        when {
            details == null -> Placeholder(260.dp, 12.dp)
            else -> AboutLine(details.description, onAbout)
        }
        if (isNarrow) {
            if (channel != null) SubscribeButton(channel, Modifier.fillMaxWidth())
            else Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(36.dp).gray(CircleShape))
        }
    }
}

@Composable
private fun Banner(url: String?, ratio: Float) {
    Box(Modifier.fillMaxWidth().aspectRatio(ratio).clip(CardShape).gray(CardShape)) {
        if (url != null) AsyncImage(url, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
private fun Facts(details: ChannelDetails) {
    if (details.handle != null) {
        Text(
            details.handle,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    MetaLine(channelCounts(details), maxLines = 2)
}

/** "1.2M subscribers · 340 videos", as far as it is known. */
@Composable
fun channelCounts(details: ChannelDetails): String = listOfNotNull(
    details.channel.subscribers.takeIf { it >= 0 }?.let { counted(R.plurals.subscribers, it) },
    details.videoCount.takeIf { it >= 0 }?.let { pluralStringResource(R.plurals.video_count, it.toInt(), it.toInt()) },
).joinToString(" · ")

@Composable
private fun AboutLine(description: String, onClick: () -> Unit) {
    val style = MaterialTheme.typography.bodySmall
    // Line breaks would end the only line too early.
    val text = remember(description) { description.replace(Regex("\\s+"), " ").trim() }
    Row(
        Modifier.fillMaxWidth().cardClickable(RoundedCornerShape(8.dp), onClick = onClick).heightIn(min = 48.dp),
        Arrangement.spacedBy(4.dp),
        Alignment.CenterVertically,
    ) {
        if (text.isNotEmpty()) {
            Text(
                text,
                Modifier.weight(1f, fill = false),
                style = style,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            stringResource(if (text.isEmpty()) R.string.channel_page_about else R.string.channel_page_more),
            style = style,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun Placeholder(width: Dp, height: Dp) =
    Box(Modifier.padding(vertical = 4.dp).widthIn(max = width).fillMaxWidth().height(height).gray(RoundedCornerShape(4.dp)))

@Composable
private fun Modifier.gray(shape: Shape) = background(MaterialTheme.colorScheme.surfaceVariant, shape)

/** Takes the place of the tabs while it is not known which ones there are. */
@Composable
fun TabsPlaceholder() {
    Row(Modifier.height(48.dp).padding(horizontal = ScreenPadding), Arrangement.spacedBy(24.dp), Alignment.CenterVertically) {
        repeat(4) { Box(Modifier.width(52.dp).height(14.dp).gray(RoundedCornerShape(4.dp))) }
    }
}
