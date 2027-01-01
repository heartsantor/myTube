package io.github.heartsantor.mytube.ui.player

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.OrientationEventListener
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.data.settings.ThemeMode
import io.github.heartsantor.mytube.player.PlaybackState
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.theme.MyTubeTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.drop

/** Height of the small bar. */
val PlayerBarHeight = 60.dp

/**
 * The player in all its sizes: the small bar at the bottom, the page with the video on top, full screen and
 * picture in picture. There is only one, so the picture moves between them without being interrupted.
 *
 * @param below height of what lies under the small bar, in pixels; less than 0 puts the bar out of sight
 */
@Composable
fun PlayerHost(sheet: PlayerSheet, below: Int, inPip: Boolean, onEnterPip: (() -> Unit)?) {
    val container = LocalContainer.current
    val controller = container.playback
    val state by controller.state.collectAsStateWithLifecycle()
    val hasVideo = state.video != null
    val messages = LocalMessages.current
    val resources = LocalResources.current

    fun close() {
        if (controller.state.value.video == null) return
        controller.stop()
        messages.show(resources.getString(R.string.player_closed), resources.getString(R.string.undo), controller::undoStop)
    }

    LaunchedEffect(sheet) { snapshotFlow { sheet.drag.settledValue }.drop(1).collect(sheet::settled) }
    LaunchedEffect(sheet, hasVideo) {
        // Asked anew, because a link that started the app may have opened a video since this was composed.
        val plays = controller.state.value.video != null
        // Playback can outlive this screen, and can be stopped from the notification.
        if (plays && sheet.place == PlayerPlace.HIDDEN) sheet.collapse()
        if (!plays && sheet.place != PlayerPlace.HIDDEN) sheet.jumpTo(PlayerPlace.HIDDEN)
    }
    LaunchedEffect(sheet) {
        snapshotFlow { sheet.drag.settledValue }.drop(1).collect { if (it == PlayerPlace.HIDDEN) close() }
    }
    LaunchedEffect(sheet, inPip) { sheet.inPip = inPip }
    TellAboutMobileData(inPip)
    val isTv = LocalIsTv.current
    val asks = state.reminder != null || state.stillWatching
    LaunchedEffect(sheet, asks) {
        // The small bar has no room for a question, and would only stand still.
        if (asks && sheet.place != PlayerPlace.FULL) if (isTv) sheet.jumpTo(PlayerPlace.FULL) else sheet.expand()
    }
    if (hasVideo) PlayerContent(sheet, state, below, inPip, onEnterPip, ::close)
}

@Composable
private fun PlayerContent(sheet: PlayerSheet, state: PlaybackState, below: Int, inPip: Boolean, onEnterPip: (() -> Unit)?, onClose: () -> Unit) {
    val container = LocalContainer.current
    val controller = container.playback
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val model = viewModel { PlayerViewModel(container) }
    val ui = remember { PlayerUi() }
    val isTv = LocalIsTv.current
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val widthDp = with(density) { window.width.toDp() }
    val isPhone = LocalConfiguration.current.smallestScreenWidthDp < 600
    val landscape = window.width > window.height
    val expanded = sheet.place == PlayerPlace.FULL
    val fullscreen = isTv || inPip || ui.fullscreen || (isPhone && landscape)
    val twoPane = !fullscreen && widthDp >= 840.dp && landscape && !settings.hideRelated
    val clock = rememberPlayerClock(
        controller.player,
        intervalMs = when {
            ui.controlsVisible || ui.showStats -> 250
            expanded -> 500
            else -> 1_000
        },
        controller,
    )
    var surface by remember { mutableStateOf<SurfaceView?>(null) }

    val activity = LocalActivity.current
    // True until the phone has been turned to where a button has turned the picture.
    var awaitsTurn by remember { mutableStateOf(false) }
    fun setFullscreen(enabled: Boolean) {
        ui.fullscreen = enabled
        awaitsTurn = isPhone && !isTv
        activity?.requestedOrientation = when {
            !isPhone -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            !enabled -> ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
            state.details?.portrait == true -> ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
            else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }
    LaunchedEffect(expanded) {
        if (!expanded) {
            ui.reset()
            awaitsTurn = false
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    DisposableEffect(activity) { onDispose { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED } }
    if (awaitsTurn) FollowSensorAgain(activity, state.details?.portrait == true) {
        ui.fullscreen = false
        awaitsTurn = false
    }
    SystemBars(activity, hidden = expanded && fullscreen && !isTv)
    KeepScreenOn(activity, enabled = clock.playing && !state.audioOnly && state.error == null)

    val leave = { if (isTv) sheet.jumpTo(PlayerPlace.MINI) else sheet.collapse() }
    // Added when it is needed and not before, because the last one goes first, and the page below may have its own.
    if (expanded && !inPip) BackHandler {
        when {
            // The way out of the lock is on the screen, so the back gesture of a child does nothing.
            ui.locked -> Unit
            ui.panel != null -> ui.panel = null
            isTv && ui.controlsVisible && clock.playing -> ui.controlsVisible = false
            ui.fullscreen && !isTv -> setFullscreen(false)
            else -> leave()
        }
    }

    val statusBar = WindowInsets.statusBars.getTop(density)
    val miniHeight = with(density) { PlayerBarHeight.roundToPx() }
    LaunchedEffect(sheet, window, below, miniHeight) {
        sheet.measure(window.height.toFloat(), miniHeight.toFloat(), below.toFloat())
    }
    val portrait = state.details?.portrait == true
    val canDrag = !isTv && !inPip && !(expanded && fullscreen)
    val dragging = Modifier.anchoredDraggable(
        sheet.drag,
        Orientation.Vertical,
        enabled = canDrag,
        flingBehavior = AnchoredDraggableDefaults.flingBehavior(
            sheet.drag,
            positionalThreshold = { it * 0.3f },
            animationSpec = tween(PlayerSheet.MOVE_MS, easing = PlayerSheet.Emphasized),
        ),
    )
    val background = MaterialTheme.colorScheme.background
    val miniBackground = MaterialTheme.colorScheme.surfaceContainerHigh

    Layout(
        contents = listOf(
            {
                // Also keeps touches from reaching the screen underneath.
                Box(
                    Modifier.pointerInput(Unit) { detectTapGestures { } }.drawBehind {
                        drawRect(if (fullscreen) Color.Black else lerp(miniBackground, background, sheet.expansion))
                        if (!fullscreen) drawRect(Color.Black, size = Size(size.width, statusBar * sheet.expansion))
                    },
                )
            },
            {
                Row(dragging.background(Color.Black)) {
                    val beside = Modifier.weight(1f)
                    // The colors for dark pages are the ones that can be seen on a picture.
                    MyTubeTheme(ThemeMode.DARK) {
                        VideoArea(
                            state, settings, clock, ui, expanded, fullscreen, inPip, ::setFullscreen,
                            onBack = { if (ui.fullscreen && !isTv) setFullscreen(false) else leave() },
                            onExpand = sheet::expand, onSurface = { surface = it }, beside,
                        )
                    }
                    val panel = ui.panel
                    if (expanded && fullscreen && panel != null && !inPip) {
                        // Beside the picture, a white area would dazzle.
                        MyTubeTheme(ThemeMode.DARK) {
                            PlayerPanel(panel, state, clock, ui, model, Modifier.fillMaxHeight().width(if (isTv) 440.dp else 360.dp))
                        }
                    }
                }
            },
            {
                if (!fullscreen) Box {
                    if (settings.ambientMode && !state.audioOnly) AmbientGlow(surface, active = expanded && clock.playing)
                    VideoInfo(state, clock, ui, model, active = expanded, Modifier.fillMaxSize(), showRelated = !twoPane)
                    // Keeps its content while it slides away.
                    var shown by remember { mutableStateOf(Panel.COMMENTS) }
                    ui.panel?.let { shown = it }
                    AnimatedVisibility(ui.panel != null, enter = slideInVertically(tween(250)) { it }, exit = slideOutVertically(tween(200)) { it }) {
                        PlayerPanel(shown, state, clock, ui, model, Modifier.fillMaxSize().navigationBarsPadding(), isSheet = true)
                    }
                }
            },
            { if (twoPane) RelatedRows(state, model.page(state.video!!.id), Modifier.fillMaxSize().padding(8.dp)) },
            { Box(dragging) { MiniPlayer(state, clock, onOpen = { if (isTv) sheet.jumpTo(PlayerPlace.FULL) else sheet.expand() }, onClose, active = !expanded) } },
        ),
        modifier = Modifier.fillMaxSize(),
    ) { (back, video, body, side, mini), constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val f = sheet.expansion
        val top = sheet.top.roundToInt()
        val mainWidth = if (twoPane) (width * 0.64f).roundToInt() else width
        val fullHeight = when {
            fullscreen -> height
            else -> minOf(mainWidth * (if (portrait) 1f else 9f / 16f), height * 0.55f).roundToInt()
        }
        val inset = if (fullscreen) 0 else statusBar
        val miniWidth = miniHeight * 16 / 9
        // Some televisions cut off the edges of the picture.
        val margin = if (isTv) ((1 - f) * 32.dp.roundToPx()).roundToInt() else 0
        val videoWidth = lerp(miniWidth, mainWidth, f)
        val videoHeight = lerp(miniHeight, fullHeight, f)
        val backHeight = lerp(miniHeight, height, f)

        val placedBack = back.map { it.measure(Constraints.fixed(width - 2 * margin, backHeight)) }
        val placedVideo = video.map { it.measure(Constraints.fixed(videoWidth, videoHeight)) }
        // Measured for the open player only, so dragging moves it without laying out its text again.
        val placedBody = body.map { it.measure(Constraints.fixed(mainWidth, (height - inset - fullHeight).coerceAtLeast(0))) }
        val placedSide = side.map { it.measure(Constraints.fixed(width - mainWidth, (height - inset).coerceAtLeast(0))) }
        val placedMini = mini.map { it.measure(Constraints.fixed(width - miniWidth - 2 * margin, miniHeight)) }

        layout(width, height) {
            placedBack.forEach { it.place(margin, top) }
            val videoTop = top + (inset * f).roundToInt()
            // Above the page, because the handle of the seek bar reaches over the edge of the picture.
            placedVideo.forEach { it.place(margin, videoTop, zIndex = 1f) }
            if (f > 0f) {
                placedBody.forEach { it.placeWithLayer(0, videoTop + videoHeight) { alpha = ((f - 0.2f) / 0.8f).coerceIn(0f, 1f) } }
                placedSide.forEach { it.placeWithLayer(mainWidth, videoTop) { alpha = f } }
            }
            if (f < 0.3f) {
                placedMini.forEach { it.placeWithLayer(margin + miniWidth, top) { alpha = (1f - f / 0.3f) * sheet.miniAlpha } }
            }
        }
    }
    if (expanded && !inPip) {
        MyTubeTheme(if (fullscreen) ThemeMode.DARK else settings.theme) { PlayerSettings(state, clock, ui, settings, onEnterPip) }
    }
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

/**
 * A button for full screen turns the picture although the phone is held upright. Once the phone is turned the same
 * way, the sensor takes over again, so turning it back works as everywhere else.
 */
@Composable
private fun FollowSensorAgain(activity: Activity?, portraitVideo: Boolean, onSensor: () -> Unit) {
    val follow by rememberUpdatedState(onSensor)
    LifecycleStartEffect(activity, portraitVideo) {
        if (activity == null || portraitVideo) return@LifecycleStartEffect onStopOrDispose {}
        val listener = object : OrientationEventListener(activity) {
            override fun onOrientationChanged(degrees: Int) {
                if (degrees == ORIENTATION_UNKNOWN) return
                val upright = degrees < 20 || degrees > 340
                val sideways = degrees in 70..110 || degrees in 250..290
                val reached = when (activity.requestedOrientation) {
                    ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT -> upright
                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE -> sideways
                    else -> false
                }
                if (!reached) return
                // Somebody who has switched turning off still wants the button to work.
                val turns = android.provider.Settings.System.getInt(activity.contentResolver, android.provider.Settings.System.ACCELEROMETER_ROTATION, 0) == 1
                if (turns) {
                    activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    follow()
                }
            }
        }
        if (listener.canDetectOrientation()) listener.enable()
        onStopOrDispose { listener.disable() }
    }
}
