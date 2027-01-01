package io.github.heartsantor.mytube.ui.player

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import coil3.compose.AsyncImage
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.settings.ResizeMode
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.player.PlaybackController
import io.github.heartsantor.mytube.player.PlaybackError
import io.github.heartsantor.mytube.player.PlaybackState
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.formatBitrate
import io.github.heartsantor.mytube.ui.formatMillis
import io.github.heartsantor.mytube.ui.settings.label
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

private const val CONTROLS_TIMEOUT_MS = 4_000L

@Composable
fun PlayerScreen(inPip: Boolean, onEnterPip: (() -> Unit)?, onBack: () -> Unit) {
    val container = LocalContainer.current
    val controller = container.playback
    val state by controller.state.collectAsStateWithLifecycle()
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val model = viewModel { PlayerViewModel(container) }
    val ui = remember { PlayerUi() }
    val clock = rememberPlayerClock(controller.player)

    val isTv = LocalIsTv.current
    val configuration = LocalConfiguration.current
    val isPhone = configuration.smallestScreenWidthDp < 600
    val landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    var wantsFullscreen by rememberSaveable { mutableStateOf(false) }
    val fullscreen = isTv || inPip || wantsFullscreen || (isPhone && landscape)

    val activity = LocalActivity.current
    fun setFullscreen(enabled: Boolean) {
        wantsFullscreen = enabled
        activity?.requestedOrientation = when {
            !isPhone -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            !enabled -> ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
            state.details?.portrait == true -> ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
            else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }
    DisposableEffect(activity) { onDispose { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED } }
    SystemBars(activity, hidden = fullscreen && !isTv)
    KeepScreenOn(activity, enabled = clock.playing && !state.audioOnly)

    BackHandler(enabled = ui.panel != null || (isTv && ui.controlsVisible && clock.playing) || (fullscreen && !isTv)) {
        when {
            ui.panel != null -> ui.panel = null
            isTv -> ui.controlsVisible = false
            else -> setFullscreen(false)
        }
    }

    Column(Modifier.fillMaxSize().background(if (fullscreen) Color.Black else MaterialTheme.colorScheme.background)) {
        Box(
            if (fullscreen) {
                Modifier.fillMaxSize()
            } else {
                Modifier.background(Color.Black).statusBarsPadding().fillMaxWidth()
                    .heightIn(max = (configuration.screenHeightDp * 0.55f).dp)
                    .aspectRatio(if (state.details?.portrait == true) 1f else 16f / 9f)
            },
        ) {
            VideoArea(controller, state, settings, clock, ui, fullscreen, inPip, ::setFullscreen, onEnterPip, onBack)
            val panel = ui.panel
            if (fullscreen && panel != null && !inPip) {
                PlayerPanel(
                    panel, state, ui, settings, model,
                    Modifier.align(Alignment.CenterEnd).fillMaxHeight().widthIn(max = 420.dp),
                )
            }
        }
        if (!fullscreen) {
            val panel = ui.panel
            if (panel != null) PlayerPanel(panel, state, ui, settings, model, Modifier.fillMaxSize().navigationBarsPadding())
            else VideoInfo(state, ui, Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun VideoArea(
    controller: PlaybackController,
    state: PlaybackState,
    settings: Settings,
    clock: PlayerClock,
    ui: PlayerUi,
    fullscreen: Boolean,
    inPip: Boolean,
    onFullscreen: (Boolean) -> Unit,
    onEnterPip: (() -> Unit)?,
    onBack: () -> Unit,
) {
    val player = controller.player
    val stepMs = settings.seekStepSec * 1000L
    val rootFocus = remember { FocusRequester() }
    val showControls = ui.controlsVisible && ui.panel == null && !inPip && state.error == null

    LaunchedEffect(showControls) { if (!showControls && ui.panel == null) runCatching { rootFocus.requestFocus() } }
    LaunchedEffect(ui.controlsVisible, ui.interactions, clock.playing) {
        if (ui.controlsVisible && clock.playing) {
            delay(CONTROLS_TIMEOUT_MS)
            ui.controlsVisible = false
        }
    }
    // Quick presses add up and turn into one jump.
    LaunchedEffect(ui.pendingSeekMs) {
        if (ui.pendingSeekMs == 0L) return@LaunchedEffect
        delay(450)
        val target = player.currentPosition + ui.pendingSeekMs
        player.seekTo(if (clock.durationMs > 0) target.coerceIn(0, clock.durationMs) else target.coerceAtLeast(0))
        ui.pendingSeekMs = 0
    }

    var heldKey by remember { mutableStateOf<Key?>(null) }
    fun onKey(key: Key): Boolean {
        when (key) {
            Key.MediaPlayPause -> player.togglePlay()
            Key.MediaPlay -> player.play()
            Key.MediaPause -> player.pause()
            Key.MediaFastForward -> ui.pendingSeekMs += stepMs
            Key.MediaRewind -> ui.pendingSeekMs -= stepMs
            Key.MediaNext -> controller.next()
            Key.MediaPrevious -> controller.previous()
            else -> {
                if (showControls || ui.panel != null || state.error != null) return false
                when (key) {
                    Key.DirectionLeft -> ui.pendingSeekMs -= stepMs
                    Key.DirectionRight -> ui.pendingSeekMs += stepMs
                    Key.DirectionUp, Key.DirectionDown -> ui.show()
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.Spacebar -> {
                        val offered = state.offeredSkip
                        if (offered != null) controller.skip(offered)
                        else {
                            player.togglePlay()
                            ui.show()
                        }
                    }
                    else -> return false
                }
            }
        }
        return true
    }

    Box(
        Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                when (event.type) {
                    KeyEventType.KeyDown -> {
                        ui.touch()
                        onKey(event.key).also { if (it) heldKey = event.key }
                    }
                    // Otherwise the release would press the button that just received focus.
                    KeyEventType.KeyUp -> (heldKey == event.key).also { if (it) heldKey = null }
                    else -> false
                }
            }
            .focusRequester(rootFocus)
            .focusable(),
    ) {
        VideoSurface(controller, settings)
        if (state.audioOnly) AsyncImage(state.video?.thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        if (inPip) return@Box
        GestureLayer(controller, settings, clock, ui, stepMs)

        AnimatedVisibility(showControls, enter = fadeIn(), exit = fadeOut()) {
            PlayerControls(controller, state, clock, ui, fullscreen, stepMs, { onFullscreen(!fullscreen) }, onEnterPip, onBack)
        }
        if (state.loading && state.error == null) {
            CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
        }
        state.error?.let { ErrorMessage(it, controller::retry, Modifier.align(Alignment.Center)) }
        if (ui.showStats) Stats(controller, clock, Modifier.align(Alignment.TopStart))
        Feedback(ui)
        SkipNotice(controller, state, showControls)
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoSurface(controller: PlaybackController, settings: Settings) {
    AndroidView(
        factory = { context ->
            PlayerView(context).apply {
                useController = false
                isFocusable = false
                descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                setKeepContentOnPlayerReset(true)
                player = controller.player
            }
        },
        update = { view ->
            view.resizeMode = when (settings.resizeMode) {
                ResizeMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                ResizeMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                ResizeMode.STRETCH -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            }
            view.subtitleView?.apply {
                setUserDefaultStyle()
                setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * settings.subtitleScale)
            }
        },
        onRelease = { it.player = null },
        modifier = Modifier.fillMaxSize(),
    )
}

/** Tap for the controls, double tap to jump, hold for double speed, swipe for brightness and volume. */
@Composable
private fun GestureLayer(controller: PlaybackController, settings: Settings, clock: PlayerClock, ui: PlayerUi, stepMs: Long) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val audio = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val step by rememberUpdatedState(stepMs)
    val brightnessLabel = stringResource(R.string.brightness)
    val volumeLabel = stringResource(R.string.volume)
    val player = controller.player

    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                var normalSpeed: Float? = null
                detectTapGestures(
                    onTap = { if (ui.controlsVisible) ui.controlsVisible = false else ui.show() },
                    onDoubleTap = { offset ->
                        when {
                            offset.x < size.width * 0.4f -> ui.pendingSeekMs -= step
                            offset.x > size.width * 0.6f -> ui.pendingSeekMs += step
                            else -> player.togglePlay()
                        }
                    },
                    onLongPress = {
                        if (clock.playing && !player.isCurrentMediaItemLive) {
                            normalSpeed = player.playbackParameters.speed
                            player.setPlaybackSpeed(2f)
                            ui.feedback = "2×"
                        }
                    },
                    onPress = {
                        tryAwaitRelease()
                        normalSpeed?.let {
                            player.setPlaybackSpeed(it)
                            normalSpeed = null
                            ui.feedback = null
                        }
                    },
                )
            }
            .pointerInput(settings.gestures) {
                if (!settings.gestures) return@pointerInput
                var left = false
                var level = 0f
                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        left = offset.x < size.width / 2
                        level = if (left) {
                            activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0 } ?: 0.5f
                        } else {
                            audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                        }
                    },
                    onDragEnd = { ui.feedback = null },
                    onDragCancel = { ui.feedback = null },
                ) { change, amount ->
                    change.consume()
                    level = (level - amount / size.height).coerceIn(0f, 1f)
                    if (left) {
                        activity?.window?.let { it.attributes = it.attributes.apply { screenBrightness = level.coerceAtLeast(0.01f) } }
                    } else {
                        audio.setStreamVolume(
                            AudioManager.STREAM_MUSIC,
                            (level * audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)).roundToInt(),
                            0,
                        )
                    }
                    ui.feedback = "${if (left) brightnessLabel else volumeLabel} ${(level * 100).roundToInt()}%"
                }
            },
    )
}

@Composable
private fun BoxScope.Feedback(ui: PlayerUi) {
    val seek = ui.pendingSeekMs
    val text = when {
        seek != 0L -> (if (seek > 0) "+" else "−") + formatMillis(abs(seek))
        else -> ui.feedback ?: return
    }
    Text(
        text,
        Modifier.align(Alignment.TopCenter).padding(top = 48.dp).clip(RoundedCornerShape(20.dp))
            .background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 18.dp, vertical = 8.dp),
        color = Color.White,
        style = MaterialTheme.typography.titleMedium,
    )
}

@Composable
private fun BoxScope.SkipNotice(controller: PlaybackController, state: PlaybackState, controlsVisible: Boolean) {
    val modifier = Modifier.align(Alignment.BottomEnd).padding(end = 24.dp, bottom = if (controlsVisible) 110.dp else 32.dp)
    val offered = state.offeredSkip
    val skipped = state.skipped
    when {
        offered != null -> Button({ controller.skip(offered) }, modifier) {
            Text(stringResource(R.string.skip_segment, stringResource(offered.category.label)))
        }
        skipped != null -> Button(controller::undoSkip, modifier) {
            Text(stringResource(R.string.skipped_segment, stringResource(skipped.category.label)) + "  ·  " + stringResource(R.string.undo))
        }
    }
}

@Composable
private fun ErrorMessage(error: PlaybackError, onRetry: () -> Unit, modifier: Modifier) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(error) { runCatching { focus.requestFocus() } }
    Column(modifier.padding(24.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
        val text = when (error) {
            PlaybackError.NETWORK -> R.string.error_network
            PlaybackError.AGE_RESTRICTED -> R.string.error_age
            PlaybackError.PRIVATE -> R.string.error_private
            PlaybackError.PAID -> R.string.error_paid
            PlaybackError.NOT_IN_COUNTRY -> R.string.error_country
            PlaybackError.BOT_CHECK -> R.string.error_bot
            PlaybackError.UNAVAILABLE -> R.string.error_unavailable
            PlaybackError.UNSUPPORTED -> R.string.error_unsupported
            PlaybackError.UNKNOWN -> R.string.error_unknown
        }
        Text(stringResource(text), color = Color.White, textAlign = TextAlign.Center)
        Button(onRetry, Modifier.focusRequester(focus)) { Text(stringResource(R.string.try_again)) }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun Stats(controller: PlaybackController, clock: PlayerClock, modifier: Modifier) {
    val player = controller.player
    val text = remember(clock.positionMs, clock.bufferedMs) {
        val video = player.videoFormat
        val audio = player.audioFormat
        buildString {
            appendLine("ID        ${player.currentMediaItem?.mediaId}")
            if (video != null) {
                appendLine("Video     ${video.width}×${video.height} @ ${video.frameRate.roundToInt()} fps")
                appendLine("          ${video.codecs} · ${formatBitrate(video.bitrate)}")
                if (video.colorInfo?.colorTransfer == C.COLOR_TRANSFER_ST2084) appendLine("          HDR10")
            }
            if (audio != null) appendLine("Audio     ${audio.codecs} · ${audio.sampleRate} Hz")
            appendLine("Buffer    ${(clock.bufferedMs - clock.positionMs).coerceAtLeast(0) / 1000} s")
            append("Dropped   ${player.videoDecoderCounters?.droppedBufferCount ?: 0} frames")
        }
    }
    Text(
        text,
        modifier.padding(12.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.7f)).padding(10.dp),
        color = Color.White,
        fontFamily = FontFamily.Monospace,
        fontSize = 11.sp,
        lineHeight = 15.sp,
    )
}

@Composable
private fun SystemBars(activity: Activity?, hidden: Boolean) {
    DisposableEffect(activity, hidden) {
        val window = activity?.window ?: return@DisposableEffect onDispose {}
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (hidden) bars.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { bars.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

@Composable
private fun KeepScreenOn(activity: Activity?, enabled: Boolean) {
    DisposableEffect(activity, enabled) {
        if (enabled) activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
}
