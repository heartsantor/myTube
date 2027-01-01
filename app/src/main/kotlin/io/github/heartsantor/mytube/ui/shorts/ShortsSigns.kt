package io.github.heartsantor.mytube.ui.shorts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.player.PlaybackError
import io.github.heartsantor.mytube.player.ShortPage
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.components.IncognitoIcon
import io.github.heartsantor.mytube.ui.components.WhileIncognito
import io.github.heartsantor.mytube.ui.formatSpeed
import io.github.heartsantor.mytube.ui.player.OnPictureButton
import kotlin.math.roundToInt

@Composable
internal fun PausedSign(visible: Boolean, modifier: Modifier) {
    AnimatedVisibility(visible, modifier, enter = fadeIn(tween(120)) + scaleIn(tween(120), 1.3f), exit = fadeOut(tween(120))) {
        Box(Modifier.size(80.dp).background(Color.Black.copy(alpha = 0.45f), CircleShape), Alignment.Center) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null, Modifier.size(52.dp), tint = Color.White)
        }
    }
}

/** What is not as usual: a changed speed, and the sound when it is off or the video is paused. */
@Composable
internal fun TopSigns(page: ShortPage?, paused: Boolean, ui: ShortsUi, model: ShortsViewModel, settings: Settings, modifier: Modifier) {
    val choices by model.players.choices.collectAsStateWithLifecycle()
    val boosted = ui.boost != ShortsBoost.OFF
    val speed = if (boosted) settings.holdSpeed else choices.speed
    Box(modifier.belowStatusBar().fillMaxWidth().heightIn(min = 48.dp)) {
        if (speed != 1f && page != null) {
            val locked = ui.boost == ShortsBoost.LOCKED
            val label = if (locked) stringResource(R.string.shorts_speed_locked, formatSpeed(speed)) else formatSpeed(speed)
            val end = Modifier.clickable(role = Role.Button) {
                ui.boost = ShortsBoost.OFF
                model.players.holdSpeed(false)
            }
            Row(
                Modifier.align(Alignment.Center).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f))
                    .then(if (locked) end.heightIn(min = 48.dp) else Modifier)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
            ) {
                Text(label, color = Color.White, style = MaterialTheme.typography.labelLarge)
                if (boosted) Icon(Icons.Filled.FastForward, contentDescription = null, Modifier.size(18.dp), tint = Color.White)
            }
        }
        if (!LocalIsTv.current) Row(Modifier.align(Alignment.CenterEnd).padding(end = 4.dp)) {
            WhileIncognito { onClick -> OverlayButton(IncognitoIcon, stringResource(R.string.incognito_on), onClick) }
            if (paused || choices.muted) {
                OverlayButton(
                    if (choices.muted) Icons.AutoMirrored.Outlined.VolumeOff else Icons.AutoMirrored.Outlined.VolumeUp,
                    stringResource(if (choices.muted) R.string.shorts_unmute else R.string.shorts_mute),
                    { model.players.setMuted(!choices.muted) },
                )
            }
        }
    }
}

/** Stays when texts and buttons are hidden, so that there is a way back to them. */
@Composable
internal fun ShowAllButton(onClick: () -> Unit, modifier: Modifier) =
    OverlayButton(Icons.Outlined.Visibility, stringResource(R.string.shorts_show_all), onClick, modifier.padding(end = 12.dp, bottom = 20.dp))

@Composable
internal fun ShortsErrorMessage(error: PlaybackError, onRetry: () -> Unit, onNext: (() -> Unit)?, modifier: Modifier) {
    val focus = remember { FocusRequester() }
    if (LocalIsTv.current) LaunchedEffect(Unit) { focus.request() }
    Column(
        modifier.background(Color.Black.copy(alpha = 0.7f), MaterialTheme.shapes.large).padding(20.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally,
    ) {
        Text(stringResource(error.text), color = Color.White, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
        OnPictureButton(stringResource(R.string.try_again), onRetry, Modifier.focusRequester(focus), strong = true)
        if (onNext != null) OnPictureButton(stringResource(R.string.shorts_next), onNext)
    }
}

/** Shorts are short, so people only need to know the reasons they can do something about. */
internal val PlaybackError.text: Int
    get() = when (this) {
        PlaybackError.NETWORK -> R.string.error_network
        PlaybackError.BOT_CHECK -> R.string.error_bot
        PlaybackError.UNSUPPORTED -> R.string.error_unsupported
        else -> R.string.shorts_error
    }

/** The signs that fly up where somebody has tapped twice. */
@Stable
internal class ThumbBurst {
    class Thumb(val id: Int, val at: Offset) {
        /** One after the other leans to the left and to the right. */
        val angle = if (id % 2 == 0) -14f else 14f
    }

    val thumbs = mutableStateListOf<Thumb>()
    private var count = 0

    fun add(at: Offset) {
        thumbs += Thumb(count++, at)
    }
}

@Composable
internal fun ThumbsInTheAir(burst: ThumbBurst) {
    burst.thumbs.forEach { thumb ->
        key(thumb.id) {
            val time = remember { Animatable(0f) }
            LaunchedEffect(thumb) {
                time.animateTo(1f, tween(700, easing = LinearEasing))
                burst.thumbs -= thumb
            }
            Icon(
                Icons.Filled.ThumbUp, contentDescription = null,
                Modifier
                    .offset { IntOffset((thumb.at.x - 36.dp.toPx()).roundToInt(), (thumb.at.y - 72.dp.toPx()).roundToInt()) }
                    .size(72.dp)
                    .graphicsLayer {
                        val t = time.value
                        val grown = minOf(1f, 0.4f + t * 4)
                        scaleX = grown
                        scaleY = grown
                        rotationZ = thumb.angle
                        translationY = -60.dp.toPx() * t
                        alpha = minOf(1f, (1 - t) * 2.5f)
                    },
                tint = Color.White,
            )
        }
    }
}
