package io.github.heartsantor.mytube.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.RemotePlaylist
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.VideoProgress
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.formatCount
import io.github.heartsantor.mytube.ui.formatDuration

private val CardShape = RoundedCornerShape(12.dp)

@Composable
fun VideoCard(
    video: Video,
    progress: VideoProgress?,
    onClick: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.cardClickable(CardShape, onMenu, onClick)) {
        Thumbnail(video.thumbnail, Modifier.fillMaxWidth()) {
            VideoBadge(video, Modifier.align(Alignment.BottomEnd).padding(6.dp))
            WatchedBar(progress, Modifier.align(Alignment.BottomStart))
        }
        Row(Modifier.padding(start = 10.dp, top = 8.dp, bottom = 10.dp)) {
            Column(Modifier.weight(1f)) {
                Text(
                    video.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                MetaLine(video.channelName)
                MetaLine(videoMeta(video))
            }
            MenuButton(onMenu)
        }
    }
}

/** The compact form used in lists next to the player and in history. */
@Composable
fun VideoRow(
    video: Video,
    progress: VideoProgress?,
    onClick: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
) {
    Row(
        modifier
            .fillMaxWidth()
            .cardClickable(CardShape, onMenu, onClick)
            .background(if (highlighted) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .padding(6.dp),
    ) {
        Thumbnail(video.thumbnail, Modifier.width(150.dp).clip(RoundedCornerShape(8.dp))) {
            VideoBadge(video, Modifier.align(Alignment.BottomEnd).padding(4.dp))
            WatchedBar(progress, Modifier.align(Alignment.BottomStart))
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                video.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            MetaLine(video.channelName)
            MetaLine(videoMeta(video))
        }
        MenuButton(onMenu)
    }
}

@Composable
fun ChannelCard(channel: Channel, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.cardClickable(CardShape, onClick = onClick).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Avatar(channel.avatar, 88.dp)
        ChannelName(channel.name, channel.verified)
        if (channel.subscribers >= 0) {
            MetaLine(stringResource(R.string.subscribers, formatCount(channel.subscribers)))
        }
    }
}

@Composable
fun PlaylistCard(
    title: String,
    thumbnail: String?,
    videoCount: Long,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.cardClickable(CardShape, onClick = onClick)) {
        Thumbnail(thumbnail, Modifier.fillMaxWidth()) {
            if (thumbnail == null) {
                Icon(
                    Icons.AutoMirrored.Filled.PlaylistPlay,
                    null,
                    Modifier.align(Alignment.Center).size(48.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                )
            }
            Row(
                Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.8f)).padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(Icons.AutoMirrored.Filled.PlaylistPlay, null, Modifier.size(16.dp), tint = Color.White)
                if (videoCount >= 0) {
                    Text(
                        pluralStringResource(R.plurals.video_count, videoCount.toInt(), videoCount.toInt()),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                    )
                }
            }
        }
        Column(Modifier.padding(10.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotEmpty()) MetaLine(subtitle)
        }
    }
}

@Composable
fun PlaylistCard(playlist: RemotePlaylist, onClick: () -> Unit, modifier: Modifier = Modifier) =
    PlaylistCard(playlist.title, playlist.thumbnail, playlist.videoCount, playlist.channelName, onClick, modifier)

@Composable
fun Avatar(url: String?, size: Dp, modifier: Modifier = Modifier) {
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
    )
}

@Composable
fun ChannelName(name: String, verified: Boolean, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            name,
            Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (verified) {
            Icon(
                Icons.Filled.CheckCircle,
                stringResource(R.string.verified),
                Modifier.padding(start = 4.dp).size(14.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Thumbnail(
    url: String?,
    modifier: Modifier,
    overlay: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit,
) {
    Box(modifier.aspectRatio(16f / 9f).clip(CardShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
        AsyncImage(url, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        overlay()
    }
}

@Composable
private fun VideoBadge(video: Video, modifier: Modifier) {
    val text = when {
        video.isLive -> stringResource(R.string.live)
        video.durationSec > 0 -> formatDuration(video.durationSec)
        else -> return
    }
    Text(
        text,
        modifier.clip(RoundedCornerShape(6.dp))
            .background(if (video.isLive) Color(0xFFD32F2F) else Color.Black.copy(alpha = 0.8f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelMedium,
        color = Color.White,
    )
}

@Composable
private fun WatchedBar(progress: VideoProgress?, modifier: Modifier) {
    if (progress == null || progress.durationMs <= 0) return
    Box(modifier.fillMaxWidth().height(4.dp).background(Color.White.copy(alpha = 0.35f))) {
        Box(Modifier.fillMaxWidth(progress.fraction).height(4.dp).background(MaterialTheme.colorScheme.primary))
    }
}

@Composable
private fun MenuButton(onMenu: () -> Unit) {
    // With a remote, a long press on the card does the same; a second stop per card would only slow people down.
    if (LocalIsTv.current) return
    IconButton(onMenu, Modifier.size(36.dp).focusProperties { canFocus = false }) {
        Icon(
            Icons.Filled.MoreVert,
            stringResource(R.string.more_options),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MetaLine(text: String) {
    if (text.isEmpty()) return
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun videoMeta(video: Video): String = listOfNotNull(
    video.views.takeIf { it > 0 }?.let { stringResource(R.string.views, formatCount(it)) },
    video.publishedText?.takeIf { it.isNotBlank() && !video.isLive },
).joinToString(" · ")
