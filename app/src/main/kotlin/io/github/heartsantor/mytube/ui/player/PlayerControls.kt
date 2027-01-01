package io.github.heartsantor.mytube.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.ClosedCaptionDisabled
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.player.PlaybackController
import io.github.heartsantor.mytube.player.PlaybackState
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.components.focusFrame
import io.github.heartsantor.mytube.ui.formatMillis

@Composable
fun PlayerControls(
    controller: PlaybackController,
    state: PlaybackState,
    clock: PlayerClock,
    ui: PlayerUi,
    fullscreen: Boolean,
    seekStepMs: Long,
    onToggleFullscreen: () -> Unit,
    onEnterPip: (() -> Unit)?,
    onBack: () -> Unit,
) {
    val isTv = LocalIsTv.current
    val video = state.video ?: return
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { playFocus.requestFocus() }

    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(
                0f to Color.Black.copy(alpha = 0.65f),
                0.35f to Color.Black.copy(alpha = 0.25f),
                0.6f to Color.Black.copy(alpha = 0.35f),
                1f to Color.Black.copy(alpha = 0.85f),
            ),
        ).padding(if (isTv) 32.dp else 8.dp),
    ) {
        Row(Modifier.fillMaxWidth().align(Alignment.TopStart), verticalAlignment = Alignment.CenterVertically) {
            if (!isTv) PlayerButton(Icons.AutoMirrored.Filled.ArrowBack, R.string.back, onBack)
            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                if (fullscreen) {
                    Text(
                        video.title,
                        color = Color.White,
                        style = if (isTv) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(video.channelName, color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (onEnterPip != null) PlayerButton(Icons.Filled.PictureInPictureAlt, R.string.picture_in_picture, onEnterPip)
        }

        Row(Modifier.align(Alignment.Center), Arrangement.spacedBy(28.dp), Alignment.CenterVertically) {
            PlayerButton(Icons.Filled.SkipPrevious, R.string.previous, { ui.touch(); controller.previous() }, size = 52.dp)
            PlayerButton(
                icon = when {
                    clock.ended -> Icons.Filled.Replay
                    clock.playing -> Icons.Filled.Pause
                    else -> Icons.Filled.PlayArrow
                },
                label = if (clock.playing) R.string.pause else R.string.play,
                onClick = { ui.touch(); controller.player.togglePlay() },
                modifier = Modifier.focusRequester(playFocus),
                size = 72.dp,
                // The spinner is drawn in the same place.
                tint = if (state.loading && !clock.playing) Color.Transparent else Color.White,
            )
            PlayerButton(Icons.Filled.SkipNext, R.string.next, { ui.touch(); controller.next() }, size = 52.dp)
        }

        Column(Modifier.align(Alignment.BottomStart)) {
            Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (video.isLive) {
                    Text(stringResource(R.string.live), color = Color(0xFFFF6B6B), style = MaterialTheme.typography.labelLarge)
                } else {
                    Text(
                        "${formatMillis(clock.positionMs)} / ${formatMillis(clock.durationMs)}",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
            SeekBar(
                clock = clock,
                segments = state.segments,
                chapters = state.details?.chapters.orEmpty(),
                frames = state.details?.frames,
                stepMs = seekStepMs,
                onSeek = { ui.touch(); controller.player.seekTo(it) },
                onInteraction = ui::touch,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (fullscreen) {
                    if (state.details?.chapters?.isNotEmpty() == true) {
                        PlayerButton(Icons.AutoMirrored.Filled.List, R.string.chapters, { ui.open(Panel.CHAPTERS) })
                    }
                    PlayerButton(
                        Icons.AutoMirrored.Filled.Chat,
                        if (video.isLive) R.string.live_chat else R.string.comments,
                        { ui.open(Panel.COMMENTS) },
                    )
                    PlayerButton(Icons.Filled.VideoLibrary, R.string.related, { ui.open(Panel.RELATED) })
                    if (state.queue.size > 1) {
                        PlayerButton(Icons.AutoMirrored.Filled.PlaylistPlay, R.string.queue, { ui.open(Panel.QUEUE) })
                    }
                }
                Spacer(Modifier.weight(1f))
                val subtitlesOn = state.tracks.subtitles.any { it.selected }
                if (state.tracks.subtitles.isNotEmpty()) {
                    PlayerButton(
                        if (subtitlesOn) Icons.Filled.ClosedCaption else Icons.Filled.ClosedCaptionDisabled,
                        R.string.subtitles,
                        { ui.open(Panel.SUBTITLES) },
                    )
                }
                PlayerButton(Icons.Filled.HighQuality, R.string.quality, { ui.open(Panel.QUALITY) })
                if (!video.isLive) PlayerButton(Icons.Filled.Speed, R.string.speed, { ui.open(Panel.SPEED) })
                PlayerButton(Icons.Filled.MoreVert, R.string.more_options, { ui.open(Panel.MORE) })
                if (!isTv) {
                    PlayerButton(
                        if (fullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                        if (fullscreen) R.string.exit_fullscreen else R.string.fullscreen,
                        onToggleFullscreen,
                    )
                }
            }
        }
    }
}

@Composable
fun PlayerButton(
    icon: ImageVector,
    label: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    tint: Color = Color.White,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .focusFrame(interaction, CircleShape, zoom = 1.1f)
            .size(size)
            .clip(CircleShape)
            .clickable(interaction, ripple(color = Color.White), onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, stringResource(label), Modifier.size(size * 0.6f), tint = tint)
    }
}
