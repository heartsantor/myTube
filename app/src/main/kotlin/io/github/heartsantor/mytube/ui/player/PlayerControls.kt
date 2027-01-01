package io.github.heartsantor.mytube.ui.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.ClosedCaptionOff
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.model.Chapter
import io.github.heartsantor.mytube.player.PlaybackState
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.components.IncognitoIcon
import io.github.heartsantor.mytube.ui.components.WhileIncognito
import io.github.heartsantor.mytube.ui.components.focusFrame
import io.github.heartsantor.mytube.ui.components.shareLink
import io.github.heartsantor.mytube.ui.formatMillis
import io.github.heartsantor.mytube.ui.formatSpeed

/** Dark enough to read white signs on a bright picture. */
val OnPictureFill = Color.Black.copy(alpha = 0.4f)

/** Darkens only the upper and lower edge, so the picture stays clear. */
@Composable
fun ControlsScrim() {
    // There the title is at the lower edge too.
    val below = if (LocalIsTv.current) arrayOf(0.45f to 0f, 0.7f to 0.6f, 1f to 0.85f) else arrayOf(0.6f to 0f, 0.85f to 0.4f, 1f to 0.65f)
    val shades = arrayOf(0f to 0.6f, 0.15f to 0.35f, 0.35f to 0f) + below
    val colors = shades.map { (place, alpha) -> place to Color.Black.copy(alpha = alpha) }.toTypedArray()
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(*colors)))
}

/** The controls for fingers. A remote gets [TvControls]. */
@Composable
fun TouchControls(
    state: PlaybackState,
    clock: PlayerClock,
    ui: PlayerUi,
    settings: Settings,
    marks: SeekMarks,
    fullscreen: Boolean,
    waiting: Boolean,
    onFullscreen: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val controller = LocalContainer.current.playback
    val player = controller.player
    // While searching for a place only the seek bar matters.
    val others by animateFloatAsState(if (ui.scrubMs == null) 1f else 0f, label = "others")
    val fading = Modifier.graphicsLayer { alpha = others }

    Box(
        Modifier.fillMaxSize().then(
            if (fullscreen) Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 12.dp, vertical = 4.dp) else Modifier,
        ),
    ) {
        TopRow(state, ui, settings, fullscreen, onBack, Modifier.align(Alignment.TopStart).then(fading))

        // A video runs from left to right in every language, so these stay in this order.
        Row(
            Modifier.align(Alignment.Center).then(fading),
            Arrangement.Absolute.spacedBy(if (fullscreen) 56.dp else 40.dp),
            Alignment.CenterVertically,
        ) {
            PlayerButton(
                Icons.Filled.SkipPrevious, R.string.previous, { ui.touch(); controller.previous() },
                enabled = state.hasPrevious, fill = OnPictureFill,
            )
            PlayerButton(
                icon = when {
                    clock.ended -> Icons.Filled.Replay
                    clock.playing -> Icons.Filled.Pause
                    else -> Icons.Filled.PlayArrow
                },
                label = if (clock.playing) R.string.pause else R.string.play,
                onClick = { ui.touch(); controller.togglePlay() },
                size = 64.dp,
                iconSize = 38.dp,
                // The sign for waiting turns in the same place.
                tint = if (waiting) Color.Transparent else Color.White,
                fill = OnPictureFill,
            )
            PlayerButton(Icons.Filled.SkipNext, R.string.next, { ui.touch(); controller.next() }, fill = OnPictureFill)
        }

        if (fullscreen) {
            Column(Modifier.align(Alignment.BottomStart)) {
                TimeRow(state, clock, ui, fullscreen, onFullscreen, fading)
                SeekBar(clock, marks, ui, settings.seekStepSec * 1000L)
                FullscreenActions(state, ui, settings, fading)
            }
        } else {
            // The seek bar lies on the edge below and needs some room for the finger.
            TimeRow(state, clock, ui, fullscreen, onFullscreen, fading.align(Alignment.BottomStart).padding(bottom = 12.dp, start = 4.dp, end = 4.dp))
        }
    }
}

@Composable
private fun TopRow(state: PlaybackState, ui: PlayerUi, settings: Settings, fullscreen: Boolean, onBack: () -> Unit, modifier: Modifier) {
    val container = LocalContainer.current
    val controller = container.playback
    val video = state.video ?: return
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        PlayerButton(Icons.Filled.KeyboardArrowDown, if (fullscreen) R.string.exit_fullscreen else R.string.minimize, onBack, iconSize = 30.dp)
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            if (fullscreen) {
                Text(video.title, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(video.channelName, color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall, maxLines = 1)
            }
        }
        WhileIncognito { onClick -> PlayerButton(IncognitoIcon, R.string.incognito_on, onClick, tint = MaterialTheme.colorScheme.primary) }
        AutoplaySwitch(settings.autoplayNext) { on ->
            ui.touch()
            container.launch { this.settings.update { it.copy(autoplayNext = on) } }
        }
        PlayerButton(
            if (state.audioOnly) Icons.Filled.Headphones else Icons.Outlined.Headphones,
            R.string.audio_only,
            { ui.touch(); controller.setAudioOnly(!state.audioOnly) },
            tint = if (state.audioOnly) MaterialTheme.colorScheme.primary else Color.White,
            on = state.audioOnly,
        )
        if (state.tracks.subtitles.isNotEmpty()) {
            val on = state.hasCaptionsOn
            PlayerButton(
                if (on) Icons.Filled.ClosedCaption else Icons.Outlined.ClosedCaptionOff,
                R.string.subtitles,
                {
                    ui.touch()
                    controller.setSubtitle(if (on) null else state.tracks.preferredSubtitle(settings.subtitleLanguage))
                },
                on = on,
            )
        }
        PlayerButton(Icons.Outlined.Settings, R.string.nav_settings, { ui.settingsPage = SettingsPage.MAIN })
    }
}

/** Shows a play sign in its handle while the next video starts by itself. */
@Composable
private fun AutoplaySwitch(on: Boolean, onChange: (Boolean) -> Unit) {
    val label = stringResource(R.string.autoplay_next)
    val interaction = remember { MutableInteractionSource() }
    val position by animateFloatAsState(if (on) 1f else 0f, label = "autoplay")
    Box(
        Modifier.size(48.dp).clip(CircleShape)
            .toggleable(on, interaction, ripple(color = Color.White), role = Role.Switch, onValueChange = onChange)
            .semantics { contentDescription = label },
        Alignment.Center,
    ) {
        Box(Modifier.size(width = 32.dp, height = 13.dp).background(Color.White.copy(alpha = 0.45f), CircleShape))
        Box(
            Modifier.offset(x = (-8).dp + 16.dp * position).size(18.dp).background(if (on) Color.White else Color(0xFFBDBDBD), CircleShape),
            Alignment.Center,
        ) {
            Icon(if (on) Icons.Filled.PlayArrow else Icons.Filled.Pause, null, Modifier.size(13.dp), tint = Color.Black)
        }
    }
}

@Composable
private fun TimeRow(
    state: PlaybackState,
    clock: PlayerClock,
    ui: PlayerUi,
    fullscreen: Boolean,
    onFullscreen: (Boolean) -> Unit,
    modifier: Modifier,
) {
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Row(Modifier.weight(1f), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { TimeAndChapter(state, clock, ui) }
        PlayerButton(
            if (fullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
            if (fullscreen) R.string.exit_fullscreen else R.string.fullscreen,
            { onFullscreen(!fullscreen) },
            size = 44.dp,
            iconSize = 26.dp,
        )
    }
}

@Composable
internal fun RowScope.TimeAndChapter(state: PlaybackState, clock: PlayerClock, ui: PlayerUi) {
    val controller = LocalContainer.current.playback
    if (clock.isLive) {
        LiveBadge(clock) {
            ui.touch()
            controller.goLive()
        }
        return
    }
    var remaining by rememberSaveable { mutableStateOf(false) }
    val time by remember(clock) {
        derivedStateOf {
            val at = ui.scrubMs ?: clock.positionMs
            (if (remaining) "−" + formatMillis(clock.durationMs - at) else formatMillis(at)) to formatMillis(clock.durationMs)
        }
    }
    PicturePill({ ui.touch(); remaining = !remaining }) {
        Text(time.first, color = Color.White, style = MaterialTheme.typography.labelMedium)
        Text("  /  " + time.second, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium)
    }
    if (state.speed != 1f) {
        PicturePill({ ui.settingsPage = SettingsPage.SPEED }) {
            Text(formatSpeed(state.speed), color = Color.White, style = MaterialTheme.typography.labelMedium)
        }
    }
    val chapters = state.details?.chapters.orEmpty()
    val chapter by remember(chapters, clock) { derivedStateOf<Chapter?> { chapters.lastOrNull { it.startMs <= (ui.scrubMs ?: clock.positionMs) } } }
    chapter?.let {
        PicturePill({ ui.open(Panel.CHAPTERS) }, Modifier.weight(1f, fill = false)) {
            Text(it.title, color = Color.White, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun LiveBadge(clock: PlayerClock, onClick: () -> Unit) = PicturePill(onClick) {
    val atEdge = clock.atLiveEdge
    Box(Modifier.size(8.dp).background(if (atEdge) Color(0xFFFF4E45) else Color(0xFFAAAAAA), CircleShape))
    Text(
        "  " + stringResource(if (atEdge) R.string.live else R.string.go_to_live),
        color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
    )
    if (!atEdge) Text("  −" + formatMillis(clock.behindLiveMs), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium)
}

/** Small text button that stays readable on any picture. */
@Composable
private fun PicturePill(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    // On a television the same things have buttons of their own, and one stop less is one press less.
    val action = if (LocalIsTv.current) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick)
    // Taller than it looks, so a finger hits it easily.
    Box(modifier.clip(CircleShape).then(action).height(40.dp), Alignment.Center) {
        Row(
            Modifier.background(OnPictureFill, CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/** What others have said about the video. */
@Composable
internal fun ConversationButtons(state: PlaybackState, ui: PlayerUi) {
    val settings by LocalContainer.current.settings.settings.collectAsStateWithLifecycle()
    if (settings.hideComments) return
    val label = if (state.video?.isLive == true) R.string.live_chat else R.string.comments
    PlayerButton(Icons.AutoMirrored.Outlined.Comment, label, { ui.open(Panel.COMMENTS) })
    if (state.details?.extras?.chatReplay != null) PlayerButton(Icons.Outlined.Forum, R.string.watch_chat_replay, { ui.open(Panel.CHAT) })
}

@Composable
private fun FullscreenActions(state: PlaybackState, ui: PlayerUi, settings: Settings, modifier: Modifier) {
    val video = state.video ?: return
    val actions = LocalActions.current
    val context = LocalContext.current
    Row(modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.background(OnPictureFill, CircleShape).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            LikeButtons(video, onPicture = true)
            ConversationButtons(state, ui)
            PlayerButton(Icons.AutoMirrored.Filled.PlaylistAdd, R.string.save, { actions.save(video) })
            PlayerButton(Icons.Outlined.Share, R.string.share, { shareLink(context, video.title, video.url) })
            if (state.queue.size > 1) PlayerButton(Icons.AutoMirrored.Filled.PlaylistPlay, R.string.queue, { ui.open(Panel.QUEUE) })
        }
        Spacer(Modifier.weight(1f))
        if (!settings.hideRelated) Row(
            Modifier.clip(CircleShape).background(OnPictureFill).clickable(role = Role.Button) { ui.open(Panel.RELATED) }.height(44.dp).padding(horizontal = 16.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.VideoLibrary, null, Modifier.size(20.dp), tint = Color.White)
            Text(stringResource(R.string.more_videos), color = Color.White, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** @param on for a button that switches something, so that a screen reader can say how it is */
@Composable
fun PlayerButton(
    icon: ImageVector,
    label: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    iconSize: Dp = 24.dp,
    enabled: Boolean = true,
    tint: Color = Color.White,
    fill: Color = Color.Transparent,
    on: Boolean? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val name = stringResource(label)
    NamedOnFocus(name, interaction) {
        Box(
            modifier
                .focusFrame(interaction, CircleShape, zoom = 1.1f)
                .size(size)
                .clip(CircleShape)
                .background(fill)
                .clickable(interaction, ripple(color = Color.White), enabled, role = Role.Button, onClick = onClick)
                .then(if (on == null) Modifier else Modifier.semantics { toggleableState = ToggleableState(on) }),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, name, Modifier.size(iconSize), tint = if (enabled) tint else tint.copy(alpha = 0.3f))
        }
    }
}
