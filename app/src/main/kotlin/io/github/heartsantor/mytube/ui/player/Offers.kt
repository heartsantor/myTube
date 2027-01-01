package io.github.heartsantor.mytube.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.player.PlaybackController
import io.github.heartsantor.mytube.player.PlaybackState
import io.github.heartsantor.mytube.player.nextBusyPart
import io.github.heartsantor.mytube.ui.components.focusFrame
import io.github.heartsantor.mytube.ui.formatMillis
import io.github.heartsantor.mytube.ui.settings.label
import kotlinx.coroutines.delay

private const val JUMP_OFFER_MS = 5_000L

/** Whoever has watched for longer does not want to jump any more. */
private const val HIGHLIGHT_UNTIL_MS = 15_000L

/** A place in the video that is one press away. [isBack] takes the last of these jumps back. */
class Jump(val toMs: Long, val isBack: Boolean = false)

/** To be called after the user has moved forward: most people do that to get to the good part. */
fun PlayerUi.offerJumpAhead(controller: PlaybackController) {
    val heat = controller.state.value.details?.extras?.heatMap.orEmpty()
    jump = nextBusyPart(controller.player.currentPosition, heat)?.let(::Jump)
}

fun PlayerUi.take(jump: Jump, controller: PlaybackController) {
    val from = controller.player.currentPosition
    controller.player.seekTo(jump.toMs)
    this.jump = if (jump.isBack) null else Jump(from, isBack = true)
}

/** Something a single press does, for as long as it makes sense. */
class Offer(val text: String, val icon: ImageVector?, val accept: () -> Unit)

/** The most urgent of what can be offered right now. */
@Composable
fun currentOffer(state: PlaybackState, clock: PlayerClock, ui: PlayerUi, highlightMs: Long?, controller: PlaybackController): Offer? {
    val jump = ui.jump
    LaunchedEffect(jump) {
        if (jump == null) return@LaunchedEffect
        delay(JUMP_OFFER_MS)
        ui.jump = null
    }
    val atStart by remember(clock) { derivedStateOf { clock.positionMs < HIGHLIGHT_UNTIL_MS } }
    val offered = state.offeredSkip
    val skipped = state.skipped
    return when {
        offered != null -> Offer(stringResource(R.string.skip_segment, stringResource(offered.category.label)), Icons.Filled.SkipNext) { controller.skip(offered) }
        skipped != null -> Offer(
            stringResource(R.string.skipped_segment, stringResource(skipped.category.label)) + "  ·  " + stringResource(R.string.undo), null, controller::undoSkip,
        )
        jump != null -> Offer(
            stringResource(if (jump.isBack) R.string.jump_back else R.string.jump_ahead, formatMillis(jump.toMs)),
            if (jump.isBack) null else Icons.Filled.FastForward,
        ) { ui.take(jump, controller) }
        atStart && highlightMs != null && highlightMs > HIGHLIGHT_UNTIL_MS ->
            Offer(stringResource(R.string.jump_to_highlight), Icons.Filled.FastForward) { ui.take(Jump(highlightMs), controller) }
        else -> null
    }
}

/** The line above the lower edge of the picture: that the sound is off, and what is on [offer]. */
@Composable
fun BottomNotices(offer: Offer?, muted: Boolean, onUnmute: () -> Unit, modifier: Modifier) {
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        if (muted) BottomNotice(stringResource(R.string.sound_off), Icons.AutoMirrored.Filled.VolumeOff, onUnmute, iconFirst = true)
        Box(Modifier.weight(1f), Alignment.CenterEnd) {
            if (offer != null) BottomNotice(offer.text, offer.icon, offer.accept)
        }
    }
}

@Composable
private fun BottomNotice(text: String, icon: ImageVector?, onClick: () -> Unit, modifier: Modifier = Modifier, iconFirst: Boolean = false) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier.focusFrame(interaction, CircleShape, zoom = 1.1f).clip(CircleShape).background(Color.White)
            .clickable(interaction, ripple(), role = Role.Button, onClick = onClick)
            .heightIn(min = 40.dp).padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
        Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
    ) {
        if (icon != null && iconFirst) Icon(icon, null, Modifier.size(20.dp), tint = Color.Black)
        Text(text, Modifier.weight(1f, fill = false), color = Color.Black, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (icon != null && !iconFirst) Icon(icon, null, Modifier.size(20.dp), tint = Color.Black)
    }
}
