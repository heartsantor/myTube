package io.github.heartsantor.mytube.ui.player

import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.player.PlaybackController
import io.github.heartsantor.mytube.player.PlaybackError
import io.github.heartsantor.mytube.player.PlaybackState
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.components.browserIntent
import io.github.heartsantor.mytube.ui.components.focusFrame
import io.github.heartsantor.mytube.ui.components.startsFocus
import io.github.heartsantor.mytube.ui.formatBitrate
import io.github.heartsantor.mytube.ui.formatDateTime
import io.github.heartsantor.mytube.ui.formatDuration
import io.github.heartsantor.mytube.ui.formatSpan
import io.github.heartsantor.mytube.ui.subscriptions.RemindButton
import io.github.heartsantor.mytube.ui.formatMillis
import io.github.heartsantor.mytube.ui.formatSpeed
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** A short text on the picture, for example while the volume changes. */
@Composable
private fun Notice(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, onClick: (() -> Unit)? = null) {
    Row(
        modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.6f))
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        Text(text, color = Color.White, style = MaterialTheme.typography.labelLarge)
        if (icon != null) Icon(icon, null, Modifier.size(18.dp), tint = Color.White)
    }
}

@Composable
fun BoxScope.Feedback(ui: PlayerUi, clock: PlayerClock, translating: Boolean, onEndBoost: () -> Unit) {
    val top = Modifier.align(Alignment.TopCenter).padding(top = 16.dp)
    val pressed = ui.pendingSeekMs
    val feedback = ui.feedback
    when {
        ui.boost == Boost.HELD -> Notice(formatSpeed(clock.speed), top, Icons.Filled.FastForward)
        ui.boost == Boost.LOCKED -> Notice(formatSpeed(clock.speed), top, Icons.Filled.Close, onEndBoost)
        pressed != 0L -> Notice((if (pressed > 0) "+" else "−") + formatMillis(abs(pressed)), top)
        feedback != null -> Notice(feedback, top)
        translating -> Notice(stringResource(R.string.translating), top)
    }
    TappedSeek(ui)
}

/** How far the quick taps have moved the video, on the side that was tapped. */
@Composable
private fun BoxScope.TappedSeek(ui: PlayerUi) {
    val controller = LocalContainer.current.playback
    LaunchedEffect(ui.tappedSeekMs) {
        val moved = ui.tappedSeekMs
        if (moved == 0L) return@LaunchedEffect
        delay(750)
        ui.tappedSeekMs = 0
        // Not before the last tap, because that could hit the button.
        if (moved > 0) ui.offerJumpAhead(controller)
    }
    // Keeps its last value while it fades.
    var shown by remember { mutableLongStateOf(0L) }
    if (ui.tappedSeekMs != 0L) shown = ui.tappedSeekMs
    val forward = shown > 0
    AnimatedVisibility(
        ui.tappedSeekMs != 0L,
        Modifier.align(if (forward) AbsoluteAlignment.CenterRight else AbsoluteAlignment.CenterLeft),
        enter = fadeIn(), exit = fadeOut(),
    ) {
        val shade = listOf(Color.Transparent, Color.Black.copy(alpha = 0.5f))
        Column(
            Modifier.fillMaxHeight().background(Brush.horizontalGradient(if (forward) shade else shade.reversed())).padding(horizontal = 44.dp),
            Arrangement.Center, Alignment.CenterHorizontally,
        ) {
            Icon(if (forward) Icons.Filled.FastForward else Icons.Filled.FastRewind, null, Modifier.size(28.dp), tint = Color.White)
            Text(
                (if (forward) "+" else "−") + stringResource(R.string.seconds_short, abs(shown) / 1000),
                color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold,
            )
        }
    }
}

/** Takes every touch. The first one only shows how to get out. */
@Composable
fun LockedLayer(onUnlock: () -> Unit) {
    var asked by remember { mutableIntStateOf(0) }
    var visible by remember { mutableStateOf(true) }
    LaunchedEffect(asked) {
        visible = true
        delay(3_000)
        visible = false
    }
    val unlock = stringResource(R.string.unlock_screen)
    Box(
        Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { asked++ } }.semantics {
            // A screen reader could not find the button while it is hidden.
            contentDescription = unlock
            onClick { onUnlock(); true }
        },
    ) {
        AnimatedVisibility(visible, Modifier.align(Alignment.TopCenter).padding(top = 24.dp), enter = fadeIn(), exit = fadeOut()) {
            Notice(unlock, Modifier, Icons.Filled.LockOpen, onUnlock)
        }
    }
}

internal val PlaybackError.text: Int
    get() = when (this) {
        PlaybackError.NETWORK -> R.string.error_network
        PlaybackError.AGE_RESTRICTED -> R.string.error_age
        PlaybackError.PRIVATE -> R.string.error_private
        PlaybackError.PAID -> R.string.error_paid
        PlaybackError.MEMBERS_ONLY -> R.string.error_members
        PlaybackError.KIDS -> R.string.error_kids
        PlaybackError.UPCOMING -> R.string.error_upcoming
        PlaybackError.NOT_IN_COUNTRY -> R.string.error_country
        PlaybackError.BOT_CHECK -> R.string.error_bot
        PlaybackError.UNAVAILABLE -> R.string.error_unavailable
        PlaybackError.UNSUPPORTED -> R.string.error_unsupported
        PlaybackError.UNKNOWN -> R.string.error_unknown
    }

/** What went wrong in plain words, and every way to go on. */
@Composable
fun ErrorMessage(error: PlaybackError, state: PlaybackState, controller: PlaybackController, onNext: (() -> Unit)?) {
    val context = LocalContext.current
    val canRetry = error in setOf(
        PlaybackError.NETWORK, PlaybackError.UPCOMING, PlaybackError.BOT_CHECK, PlaybackError.UNSUPPORTED, PlaybackError.UNKNOWN,
    )
    val browser = state.video?.let { video -> remember(video.url) { browserIntent(context, video.url) } }
    // Very large letters need more room than a small picture has.
    Column(Modifier.padding(horizontal = 24.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
        Text(stringResource(error.text), color = Color.White, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
        val skipAt = state.skipAtMs
        val opensAt = state.opensAtMs
        if (skipAt != null) Text(stringResource(R.string.up_next_in, secondsUntil(skipAt)), color = Color.White.copy(alpha = 0.8f))
        else if (opensAt != null) Countdown(opensAt)
        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            val first = Modifier.startsFocus()
            val planned = state.video?.takeIf { opensAt != null && it.isUpcoming }
            if (planned != null) RemindButton(planned)
            if (canRetry) OnPictureButton(stringResource(R.string.try_again), controller::retry, first, strong = true)
            if (onNext != null) OnPictureButton(stringResource(R.string.next_video), onNext, if (canRetry) Modifier else first, strong = !canRetry)
            if (skipAt != null) OnPictureButton(stringResource(R.string.stay_here), controller::cancelSkip)
            if (browser != null && !canRetry) OnPictureButton(stringResource(R.string.open_in_browser), { runCatching { context.startActivity(browser) } })
        }
    }
}

/** How long it takes until a planned video starts, and when that is. It then begins by itself. */
@Composable
private fun Countdown(opensAtMs: Long) {
    val seconds = secondsUntil(opensAtMs)
    Text(
        when {
            seconds == 0 -> stringResource(R.string.starts_any_moment)
            seconds < 3600 -> formatDuration(seconds.toLong())
            seconds < 2 * SECONDS_A_DAY -> formatSpan(seconds * 1000L)
            else -> pluralStringResource(R.plurals.days, seconds / SECONDS_A_DAY, seconds / SECONDS_A_DAY)
        },
        color = Color.White, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center,
    )
    Text(stringResource(R.string.starts_at, formatDateTime(opensAtMs)), color = Color.White.copy(alpha = 0.8f), textAlign = TextAlign.Center)
}

private const val SECONDS_A_DAY = 24 * 3600

@Composable
fun OnPictureButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, strong: Boolean = false) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier.focusFrame(interaction, CircleShape, zoom = 1.1f).clip(CircleShape)
            .background(if (strong) Color.White else Color.White.copy(alpha = 0.2f))
            .clickable(interaction, ripple(), role = Role.Button, onClick = onClick).height(40.dp).padding(horizontal = 18.dp),
        Alignment.Center,
    ) { Text(text, color = if (strong) Color.Black else Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
}

/** Technical details of what is playing. */
@OptIn(UnstableApi::class)
@Composable
fun Stats(clock: PlayerClock, modifier: Modifier) {
    val player = LocalContainer.current.playback.player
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
