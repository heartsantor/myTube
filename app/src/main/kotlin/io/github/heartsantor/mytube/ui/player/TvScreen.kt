package io.github.heartsantor.mytube.ui.player

import android.text.format.DateFormat
import android.view.Display
import androidx.activity.compose.LocalActivity
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import kotlinx.coroutines.delay
import java.util.Date
import kotlin.math.abs
import kotlin.math.roundToInt

/** Shows the name of a button below it while a remote is on it, because an icon alone can be a riddle. */
@Composable
internal fun NamedOnFocus(name: String, interaction: InteractionSource, button: @Composable () -> Unit) {
    if (!LocalIsTv.current) return button()
    val focused by interaction.collectIsFocusedAsState()
    Box(contentAlignment = Alignment.Center) {
        button()
        if (focused) {
            Text(
                name,
                Modifier.align(Alignment.BottomCenter).offset(y = 24.dp).wrapContentSize(unbounded = true)
                    .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp)
                    .clearAndSetSemantics { },
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
            )
        }
    }
}

/** What time it is, and when the video will be over. */
@Composable
internal fun TimeOfDay(clock: PlayerClock, modifier: Modifier = Modifier) {
    val format = DateFormat.getTimeFormat(LocalContext.current)
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            now = System.currentTimeMillis()
        }
    }
    Column(modifier, Arrangement.spacedBy(2.dp), Alignment.End) {
        Text(format.format(Date(now)), color = Color.White, style = MaterialTheme.typography.headlineSmall)
        if (!clock.isLive && clock.durationMs > 0) {
            val end = now + ((clock.durationMs - clock.positionMs) / clock.speed).toLong()
            Text(
                stringResource(R.string.ends_at, format.format(Date(end))),
                color = Color.White.copy(alpha = 0.75f),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** A picture that stands still for long can burn into a screen, so it gets darker until the next key. */
@Composable
internal fun DimWhilePaused(ui: PlayerUi, clock: PlayerClock) {
    var dark by remember { mutableStateOf(false) }
    LaunchedEffect(clock.playing, ui.interactions) {
        dark = false
        if (clock.playing) return@LaunchedEffect
        delay(DIM_AFTER_MS)
        dark = true
    }
    val alpha by animateFloatAsState(if (dark) 0.75f else 0f, tween(if (dark) 1_500 else 200), label = "dim")
    Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }.background(Color.Black))
}

private const val DIM_AFTER_MS = 2 * 60_000L

/**
 * Lets a television change its picture rate to the one of the video. Films have 24 pictures per second, which a screen
 * with 60 can only show unevenly. The screen goes black for a moment then, so somebody has to ask for it.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun MatchFrameRate(clock: PlayerClock) {
    val window = LocalActivity.current?.window ?: return
    val display = LocalView.current.display ?: return
    val player = LocalContainer.current.playback.player
    val rate = if (clock.hasPicture) player.videoFormat?.frameRate?.takeIf { it != Format.NO_VALUE.toFloat() } else null
    LaunchedEffect(rate) {
        if (rate != null) window.attributes = window.attributes.apply { preferredDisplayModeId = display.modeFor(rate) }
    }
    DisposableEffect(window) {
        onDispose { window.attributes = window.attributes.apply { preferredDisplayModeId = 0 } }
    }
}

/** 0 when the screen can stay as it is. */
private fun Display.modeFor(rate: Float): Int {
    val modes = supportedModes.filter { it.physicalWidth == mode.physicalWidth && it.physicalHeight == mode.physicalHeight }
    val best = screenRateFor(rate, modes.map { it.refreshRate }) ?: return 0
    return modes.first { it.refreshRate == best }.modeId
}

/** The highest of [available] that shows every picture of a video equally long, or null if there is none. */
internal fun screenRateFor(videoRate: Float, available: List<Float>): Float? {
    if (videoRate <= 0) return null
    /** 23.976 pictures on a screen with 24 is one doubled picture in 40 seconds, which nobody sees. */
    fun fits(screen: Float): Boolean {
        val times = (screen / videoRate).roundToInt()
        return times >= 1 && abs(screen / videoRate - times) < 0.01f * times
    }
    return available.filter(::fits).maxOrNull()
}
