package io.github.heartsantor.mytube.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.RemotePlaylist
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.VideoProgress
import io.github.heartsantor.mytube.model.isWatched
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.counted
import io.github.heartsantor.mytube.ui.formatDuration
import io.github.heartsantor.mytube.ui.videoMeta

val CardShape = RoundedCornerShape(12.dp)

/** True in a list of one column on a phone, where pictures take the whole width. */
val LocalEdgeToEdge = compositionLocalOf { false }

/**
 * The large form: picture on top, channel picture and text below. On a phone it runs from edge to edge,
 * in a grid it has rounded corners.
 */
@Composable
fun VideoCard(
    video: Video,
    progress: VideoProgress?,
    onClick: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
    /** Narrow cards in a row have no room for the channel's picture. */
    showAvatar: Boolean = true,
) {
    val edgeToEdge = LocalEdgeToEdge.current
    val shape = if (edgeToEdge) RectangleShape else CardShape
    var focused by remember { mutableStateOf(false) }
    Column(modifier.onFocusChanged { focused = it.hasFocus }.cardClickable(shape, onMenu, onClick)) {
        Thumbnail(video.thumbnail, Modifier.fillMaxWidth(), shape) {
            MovingPicture(video, focused)
            VideoBadge(video, Modifier.align(Alignment.BottomEnd).padding(8.dp))
            WatchedBar(progress, Modifier.align(Alignment.BottomStart))
        }
        val side = if (edgeToEdge) 12.dp else textInset()
        Row(Modifier.padding(start = side, top = 12.dp, end = if (LocalIsTv.current) side else 0.dp, bottom = if (edgeToEdge) 16.dp else 8.dp)) {
            if (showAvatar) {
                val actions = LocalActions.current
                val goToChannel = stringResource(R.string.go_to_channel)
                Avatar(
                    video.channelAvatar, 36.dp,
                    Modifier.then(
                        if (LocalIsTv.current || video.channelId.isEmpty()) Modifier
                        else Modifier
                            .clickable(interactionSource = null, indication = null, role = Role.Button) { actions.openChannel(video.channelId) }
                            .semantics { contentDescription = goToChannel },
                    ),
                    name = video.channelName,
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                CardTitle(
                    video,
                    if (showAvatar) MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp, lineHeight = 20.sp) else MaterialTheme.typography.titleSmall,
                )
                Spacer(Modifier.height(3.dp))
                if (showAvatar) {
                    MetaLine(listOf(video.channelName, videoMeta(video)).filter(String::isNotEmpty).joinToString(" · "), maxLines = 2)
                } else {
                    MetaLine(video.channelName)
                    MetaLine(videoMeta(video))
                }
            }
            MenuButton(onMenu)
        }
    }
}

/** An upright card for a Short. */
@Composable
fun ShortCard(video: Video, onClick: () -> Unit, onMenu: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.aspectRatio(9f / 16f).cardClickable(CardShape, onMenu, onClick).background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        AsyncImage(video.thumbnail, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))))
                .padding(start = 10.dp, end = 10.dp, top = 32.dp, bottom = 10.dp),
        ) {
            CardTitle(video, MaterialTheme.typography.titleSmall, Color.White)
            if (video.views > 0) {
                Text(
                    videoMeta(video.copy(publishedText = null, publishedAt = null)),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.85f),
                )
            }
        }
        if (!LocalIsTv.current) {
            IconButton(onMenu, Modifier.align(Alignment.TopEnd)) {
                Icon(Icons.Filled.MoreVert, stringResource(R.string.more_options), tint = Color.White)
            }
        }
    }
}

/** The compact form used in lists next to the player and in history. */
@Composable
fun VideoRow(
    video: Video,
    progress: VideoProgress?,
    onClick: () -> Unit,
    /** Null while tapping means something else, such as ticking the video. */
    onMenu: (() -> Unit)?,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    pictureWidth: Dp = 160.dp,
) {
    Row(
        modifier
            .fillMaxWidth()
            .cardClickable(CardShape, onMenu, onClick)
            .background(if (highlighted) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Thumbnail(video.thumbnail, Modifier.width(pictureWidth), RoundedCornerShape(8.dp)) {
            VideoBadge(video, Modifier.align(Alignment.BottomEnd).padding(4.dp))
            WatchedBar(progress, Modifier.align(Alignment.BottomStart))
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            CardTitle(video, MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(2.dp))
            MetaLine(video.channelName)
            MetaLine(videoMeta(video))
        }
        if (onMenu != null) MenuButton(onMenu)
    }
}

@Composable
fun ChannelCard(channel: Channel, onClick: () -> Unit, modifier: Modifier = Modifier) {
    if (LocalEdgeToEdge.current) return ChannelRow(channel, onClick, modifier)
    Column(
        modifier.cardClickable(CardShape, onClick = onClick).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Avatar(channel.avatar, 88.dp, name = channel.name)
        ChannelName(channel.name, channel.verified)
        if (channel.subscribers >= 0) {
            MetaLine(counted(R.plurals.subscribers, channel.subscribers))
        }
    }
}

@Composable
fun ChannelRow(
    channel: Channel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    avatarSize: Dp = 72.dp,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().cardClickable(CardShape, onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(channel.avatar, avatarSize, name = channel.name)
        Column(Modifier.weight(1f)) {
            ChannelName(channel.name, channel.verified)
            if (channel.subscribers >= 0) {
                MetaLine(counted(R.plurals.subscribers, channel.subscribers))
            }
        }
        trailing()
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
    if (LocalEdgeToEdge.current) return PlaylistRow(title, thumbnail, videoCount, subtitle, onClick, modifier)
    Column(modifier.cardClickable(CardShape, onClick = onClick)) {
        PlaylistPicture(thumbnail, videoCount, Modifier.fillMaxWidth(), CardShape)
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
fun PlaylistRow(
    title: String,
    thumbnail: String?,
    videoCount: Long,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().cardClickable(CardShape, onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlaylistPicture(thumbnail, videoCount, Modifier.width(160.dp), RoundedCornerShape(8.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotEmpty()) MetaLine(subtitle)
        }
        trailing()
    }
}

/** The cover of a playlist with the number of its videos, which is negative when it is not known. */
@Composable
fun PlaylistPicture(thumbnail: String?, videoCount: Long, modifier: Modifier, shape: Shape) = Thumbnail(thumbnail, modifier, shape) {
    if (thumbnail == null) {
        Icon(
            Icons.AutoMirrored.Filled.PlaylistPlay, null, Modifier.align(Alignment.Center).size(36.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (videoCount < 0) return@Thumbnail
    val spoken = pluralStringResource(R.plurals.video_count, videoCount.toInt(), videoCount.toInt())
    Row(
        Modifier.clearAndSetSemantics { contentDescription = spoken }.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(5.dp))
            .background(Color.Black.copy(alpha = 0.7f)).padding(start = 3.dp, top = 1.dp, end = 6.dp, bottom = 1.dp),
        Arrangement.spacedBy(3.dp),
        Alignment.CenterVertically,
    ) {
        Icon(Icons.AutoMirrored.Filled.PlaylistPlay, null, Modifier.size(14.dp), tint = Color.White)
        Text(videoCount.toString(), style = MaterialTheme.typography.labelMedium, color = Color.White)
    }
}

@Composable
fun PlaylistCard(playlist: RemotePlaylist, onClick: () -> Unit, modifier: Modifier = Modifier) =
    PlaylistCard(playlist.title, playlist.thumbnail, playlist.videoCount, playlist.channelName, onClick, modifier)

/** Shows the first letter of [name] until the picture is there, or when there is none. */
@Composable
fun Avatar(url: String?, size: Dp, modifier: Modifier = Modifier, name: String = "") {
    Box(modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant), Alignment.Center) {
        val letter = name.trim().take(1).uppercase()
        if (letter.isNotEmpty()) {
            // The name is always beside it, so a screen reader would only add a single letter.
            Text(
                letter, Modifier.clearAndSetSemantics {},
                fontSize = (size.value * 0.42f).sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (url != null) AsyncImage(url, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
fun ChannelName(name: String, verified: Boolean, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.titleSmall) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            name,
            Modifier.weight(1f, fill = false),
            style = style,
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
    shape: Shape,
    overlay: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.aspectRatio(16f / 9f).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant)) {
        AsyncImage(url, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        overlay()
    }
}

/** The length, or what makes the video special. */
@Composable
private fun VideoBadge(video: Video, modifier: Modifier) {
    val text = when {
        video.isLive -> stringResource(R.string.live)
        video.isUpcoming -> stringResource(R.string.upcoming)
        video.durationSec > 0 -> formatDuration(video.durationSec)
        else -> return
    }
    Row(
        modifier.clip(RoundedCornerShape(5.dp))
            .background(if (video.isLive) Color(0xFFCC0000) else Color.Black.copy(alpha = 0.7f))
            .padding(horizontal = 5.dp, vertical = 1.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (video.isLive) Icon(Icons.Filled.Sensors, null, Modifier.size(12.dp), tint = Color.White)
        Text(text, style = MaterialTheme.typography.labelMedium, color = Color.White)
    }
}

@Composable
private fun WatchedBar(progress: VideoProgress?, modifier: Modifier) {
    if (progress == null || progress.durationMs <= 0) return
    Box(modifier.fillMaxWidth().height(4.dp).background(Color.White.copy(alpha = 0.35f))) {
        // A video seen to its end may stop a moment before it.
        Box(Modifier.fillMaxWidth(if (progress.isWatched) 1f else progress.fraction).height(4.dp).background(MaterialTheme.colorScheme.primary))
    }
}

@Composable
fun MenuButton(onMenu: () -> Unit) {
    // With a remote, a long press on the card does the same; a second stop per card would only slow people down.
    if (LocalIsTv.current) return
    IconButton(onMenu, Modifier.size(width = 44.dp, height = 40.dp).focusProperties { canFocus = false }) {
        Icon(
            Icons.Filled.MoreVert,
            stringResource(R.string.more_options),
            Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** How far the text of a card is from its side. On TV the frame around the chosen card needs room. */
@Composable
internal fun textInset(): Dp = if (LocalIsTv.current) 10.dp else 4.dp

@Composable
fun MetaLine(text: String, maxLines: Int = 1) {
    if (text.isEmpty()) return
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}
