package io.github.heartsantor.mytube.ui.player

import android.graphics.Typeface
import android.view.SurfaceView
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import coil3.compose.AsyncImage
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.settings.CaptionBackground
import io.github.heartsantor.mytube.data.settings.ResizeMode
import io.github.heartsantor.mytube.data.settings.SegmentAction
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.player.PlaybackState
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.components.FocusKeeper
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.rememberFocusKeeperState
import kotlinx.coroutines.delay

private const val CONTROLS_TIMEOUT_MS = 3_500L

/** The picture with everything that lies on it. */
@Composable
fun VideoArea(
    state: PlaybackState,
    settings: Settings,
    clock: PlayerClock,
    ui: PlayerUi,
    expanded: Boolean,
    fullscreen: Boolean,
    inPip: Boolean,
    onFullscreen: (Boolean) -> Unit,
    onBack: () -> Unit,
    onExpand: () -> Unit,
    onSurface: (SurfaceView?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val controller = LocalContainer.current.playback
    val player = controller.player
    val isTv = LocalIsTv.current
    val rootFocus = remember { FocusRequester() }
    // Something that has to be answered first.
    val question = state.ended || state.upNext != null || state.stillWatching || state.reminder != null
    val waiting = rememberWaiting(state.loading && state.error == null)
    val showControls = ui.controlsVisible && ui.panel == null && ui.settingsPage == null && !inPip && !ui.locked && state.error == null && !question

    val messages = LocalMessages.current
    // The same as long as the controls stay, so that a closed settings page leads back to the button it was opened with.
    val buttons = key(ui.controlsVisible) { rememberFocusKeeperState() }
    var hasFocus by remember { mutableStateOf(false) }
    val needsKeys = expanded && !showControls && ui.panel == null && state.error == null && !question && !messages.asks
    LaunchedEffect(expanded) { if (expanded) rootFocus.requestFocus() }
    LaunchedEffect(needsKeys, hasFocus) {
        // Somebody with a keyboard can be on the page below while the controls go.
        if (needsKeys && (isTv || hasFocus)) rootFocus.requestFocus()
    }
    LaunchedEffect(state.video?.id) { ui.startVideo(controller) }
    LaunchedEffect(fullscreen) { if (!fullscreen) ui.zoom.reset() }
    HideControls(ui, clock)
    AddUpPresses(ui)
    TellAboutRefusal(state.translation, controller)
    val highlightMs = state.marks.highlightMs.takeIf { settings.highlights }
    // A remote has a button of its own for it, because OK should go on to pause.
    val offer = currentOffer(state, clock, ui, highlightMs.takeIf { !isTv }, controller)

    Box(
        modifier.fillMaxSize()
            .onFocusChanged {
                hasFocus = it.hasFocus
                buttons.windowHasFocus = it.hasFocus && !it.isFocused
            }
            .playerKeys(state, ui, settings, offer, showControls || question).focusRequester(rootFocus).focusable(enabled = expanded),
    ) {
        VideoSurface(settings, ui.zoom, onSurface)
        state.translation?.let { if (it.cues.isNotEmpty()) TranslatedCaptions(it, player, settings) }
        if (state.audioOnly || !clock.hasPicture) {
            AsyncImage(state.video?.thumbnail, null, Modifier.fillMaxSize().background(Color.Black), contentScale = ContentScale.Fit)
        }
        if (inPip) {
            PipNotice(state)
            return@Box
        }
        if (!expanded) {
            // The title beside it opens the player too, and has a name.
            Box(Modifier.fillMaxSize().clearAndSetSemantics { }.focusProperties { canFocus = false }.clickable(onClick = onExpand))
            return@Box
        }

        if (isTv) {
            DimWhilePaused(ui, clock)
            if (settings.matchFrameRate) MatchFrameRate(clock)
        } else GestureLayer(state.video?.title.orEmpty(), settings, clock, ui, fullscreen, onFullscreen)
        AnimatedVisibility(showControls, enter = fadeIn(tween(150)), exit = fadeOut(tween(200))) { ControlsScrim() }
        val marks = remember(state.marks, state.details, state.loop, settings) {
            SeekMarks(
                segments = state.marks.segments.filter { settings.actionFor(it.category) != SegmentAction.OFF },
                chapters = state.details?.chapters.orEmpty(),
                frames = state.details?.frames,
                heat = state.details?.extras?.heatMap.orEmpty().map { it.score },
                mostReplayedMs = state.details?.extras?.mostReplayedMs,
                loop = state.loop,
                highlightMs = highlightMs,
            )
        }
        if (!fullscreen && !clock.isLive) {
            // Without the controls a thin line stays, so the progress can always be seen.
            SeekBar(
                clock, marks, ui, settings.seekStepSec * 1000L,
                Modifier.align(Alignment.BottomCenter), atEdge = true, active = showControls,
            )
        }
        AnimatedVisibility(showControls, enter = fadeIn(tween(150)), exit = fadeOut(tween(200))) {
            if (isTv) FocusKeeper(buttons, page = null, free = { !showControls || messages.asks }) { TvControls(state, clock, ui, settings, marks) }
            else TouchControls(state, clock, ui, settings, marks, fullscreen, waiting, onFullscreen, onBack)
        }

        if (waiting) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White, strokeWidth = 3.dp)
        if (state.audioOnly && !showControls && state.error == null && !question) {
            OnPictureButton(stringResource(R.string.show_video), { controller.setAudioOnly(false) }, Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp))
        }
        val error = state.error
        if (error != null) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.8f)))
            val next = if (state.hasNext || state.details?.related?.isNotEmpty() == true) controller::next else null
            FocusKeeper(rememberFocusKeeperState(), page = error, Modifier.align(Alignment.Center), free = messages::asks) {
                ErrorMessage(error, state, controller, next)
            }
            PictureBackButton(fullscreen, onBack)
        }
        val upNext = state.upNext
        val reminder = state.reminder
        when {
            state.error != null -> Unit
            reminder != null -> ReminderCard(reminder, controller::dismissReminder, controller::stop)
            state.stillWatching -> StillWatchingCard()
            upNext != null -> UpNextCard(upNext, fullscreen)
            state.ended -> EndScreen(state, settings, fullscreen, onBack)
        }
        if (ui.showStats) Stats(clock, Modifier.align(Alignment.TopStart))
        Feedback(ui, clock, translating = state.translation?.cues?.isEmpty() == true) { ui.endBoost(controller) }
        BottomNotices(
            offer, state.muted, { controller.setMuted(false) },
            Modifier.align(Alignment.BottomCenter)
                .padding(horizontal = if (isTv) 48.dp else 16.dp).padding(bottom = if (!showControls) 24.dp else if (fullscreen) 120.dp else 52.dp),
        )
        if (ui.locked) LockedLayer { ui.locked = false; ui.show() }
    }
}

@Composable
private fun HideControls(ui: PlayerUi, clock: PlayerClock) {
    // People who use a screen reader or a switch have asked their device for more time.
    val timeout = LocalAccessibilityManager.current
        ?.calculateRecommendedTimeoutMillis(CONTROLS_TIMEOUT_MS, containsIcons = true, containsText = true, containsControls = true) ?: CONTROLS_TIMEOUT_MS
    // The seek bar must not go away under a finger that rests on it.
    val waits = ui.scrubMs == null && clock.playing
    LaunchedEffect(ui.controlsVisible, ui.interactions, waits) {
        if (ui.controlsVisible && waits && timeout < Long.MAX_VALUE) {
            delay(timeout)
            ui.controlsVisible = false
        }
    }
}

/** Quick presses on a remote add up and turn into one jump. */
@Composable
private fun AddUpPresses(ui: PlayerUi) {
    val controller = LocalContainer.current.playback
    LaunchedEffect(ui.pendingSeekMs) {
        if (ui.pendingSeekMs == 0L) return@LaunchedEffect
        delay(450)
        val step = ui.pendingSeekMs
        controller.seekBy(step)
        ui.pendingSeekMs = 0
        if (step > 0) ui.offerJumpAhead(controller)
    }
}

/** A short wait is not worth a sign; it would only flicker. */
@Composable
private fun rememberWaiting(loading: Boolean): Boolean {
    var waiting by remember { mutableStateOf(false) }
    LaunchedEffect(loading) {
        if (loading) delay(400)
        waiting = loading
    }
    return waiting && loading
}

private val DIGITS = listOf(Key.Zero, Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine)
private val SEEK_KEYS = setOf(Key.DirectionLeft, Key.DirectionRight, Key.MediaFastForward, Key.MediaRewind)

/** @param buttonsVisible the arrow keys then move between buttons instead of seeking */
@Composable
private fun Modifier.playerKeys(state: PlaybackState, ui: PlayerUi, settings: Settings, offer: Offer?, buttonsVisible: Boolean): Modifier {
    val controller = LocalContainer.current.playback
    val player = controller.player
    val stepMs = settings.seekStepSec * 1000L
    var heldKey by remember { mutableStateOf<Key?>(null) }

    /** @param first false while the key is held down. Only what jumps or moves may go on then. */
    fun onKey(key: Key, first: Boolean): Boolean {
        when (key) {
            Key.MediaPlayPause -> if (first) controller.togglePlay()
            Key.MediaPlay -> if (first) controller.resume()
            Key.MediaPause -> player.pause()
            Key.MediaFastForward -> ui.pendingSeekMs += stepMs
            Key.MediaRewind -> ui.pendingSeekMs -= stepMs
            Key.MediaNext, Key.ChannelUp -> if (first) controller.next()
            Key.MediaPrevious, Key.ChannelDown -> if (first) controller.previous()
            else -> {
                if (buttonsVisible || ui.panel != null || state.error != null) return false
                when (key) {
                    Key.DirectionLeft -> ui.pendingSeekMs -= stepMs
                    Key.DirectionRight -> ui.pendingSeekMs += stepMs
                    Key.DirectionUp, Key.DirectionDown -> ui.show()
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.Spacebar -> if (first) {
                        if (offer != null) {
                            offer.accept()
                        } else {
                            controller.togglePlay()
                            ui.show()
                        }
                    }
                    else -> {
                        // As on a computer: 3 goes to 30 percent of the video.
                        val digit = DIGITS.indexOf(key)
                        if (digit < 0 || player.isCurrentMediaItemLive || player.duration == C.TIME_UNSET) return false
                        if (first) player.seekTo(player.duration * digit / 10)
                    }
                }
            }
        }
        return true
    }
    return onPreviewKeyEvent { event ->
        when (event.type) {
            KeyEventType.KeyDown -> {
                ui.touch()
                onKey(event.key, first = event.nativeKeyEvent.repeatCount == 0).also { if (it) heldKey = event.key }
            }
            // Otherwise the release would press the button that just received focus.
            KeyEventType.KeyUp -> (heldKey == event.key).also { if (it) heldKey = null }
            else -> false
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoSurface(settings: Settings, zoom: PictureZoom, onSurface: (SurfaceView?) -> Unit) {
    val player = LocalContainer.current.playback.player
    AndroidView(
        factory = { context ->
            PlayerView(context).apply {
                useController = false
                isFocusable = false
                descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                setKeepContentOnPlayerReset(true)
                this.player = player
                onSurface(videoSurfaceView as? SurfaceView)
            }
        },
        update = { view ->
            view.resizeMode = when (settings.resizeMode) {
                ResizeMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                ResizeMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                ResizeMode.STRETCH -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            }
            view.subtitleView?.follow(settings)
            // Only the picture, so that the captions stay where they are.
            view.videoSurfaceView?.apply {
                scaleX = zoom.scale
                scaleY = zoom.scale
                translationX = zoom.offset.x
                translationY = zoom.offset.y
            }
        },
        onRelease = {
            it.player = null
            onSurface(null)
        },
        modifier = Modifier.fillMaxSize(),
    )
}

/** Looks as the user wants all captions to look. */
@OptIn(UnstableApi::class)
internal fun SubtitleView.follow(settings: Settings) {
    setApplyEmbeddedStyles(false)
    setStyle(settings.captionStyle())
    setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * settings.subtitleScale)
}

@OptIn(UnstableApi::class)
internal fun Settings.captionStyle() = CaptionStyleCompat(
    Color(captionColor).toArgb(),
    when (captionBackground) {
        CaptionBackground.NONE -> Color.Transparent
        CaptionBackground.TRANSPARENT -> Color.Black.copy(alpha = 0.65f)
        CaptionBackground.SOLID -> Color.Black
    }.toArgb(),
    Color.Transparent.toArgb(),
    if (captionBackground == CaptionBackground.NONE) CaptionStyleCompat.EDGE_TYPE_OUTLINE else CaptionStyleCompat.EDGE_TYPE_NONE,
    Color.Black.toArgb(),
    Typeface.DEFAULT,
)
