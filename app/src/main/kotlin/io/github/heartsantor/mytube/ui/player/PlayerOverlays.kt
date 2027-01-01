package io.github.heartsantor.mytube.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.player.PlaybackState
import io.github.heartsantor.mytube.player.Reminder
import io.github.heartsantor.mytube.player.UpNext
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.components.FocusKeeper
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.rememberFocusKeeperState
import io.github.heartsantor.mytube.ui.components.startsFocus
import kotlinx.coroutines.delay

/** Whole seconds until [atMs], a time of the system clock. */
@Composable
internal fun secondsUntil(atMs: Long): Int {
    val seconds by produceState(left(atMs), atMs) {
        while (true) {
            value = left(atMs)
            delay(200)
        }
    }
    return seconds
}

private fun left(atMs: Long) = ((atMs - System.currentTimeMillis() + 999) / 1000).toInt().coerceAtLeast(0)

/** The next video with a countdown. It starts by itself unless the user says otherwise. */
@Composable
fun UpNextCard(next: UpNext, fullscreen: Boolean) {
    val controller = LocalContainer.current.playback
    val seconds = secondsUntil(next.startsAtMs)
    val total = remember(next) { seconds.coerceAtLeast(1) }
    PictureCover {
        Text(stringResource(R.string.up_next_in, seconds), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge)
        Row(Modifier.widthIn(max = 520.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Box(
                Modifier.width(if (fullscreen) 200.dp else 128.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(Color.DarkGray),
                Alignment.Center,
            ) {
                AsyncImage(next.video.thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
                CircularProgressIndicator({ 1f - seconds.toFloat() / total }, color = Color.White, trackColor = Color.White.copy(alpha = 0.3f), strokeWidth = 3.dp)
            }
            Column(Modifier.weight(1f, fill = false)) {
                Text(next.video.title, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(next.video.channelName, color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall, maxLines = 1)
            }
        }
        Answers(
            stringResource(R.string.play_now) to controller::playUpNext,
            stringResource(R.string.cancel) to controller::cancelUpNext,
        )
    }
}

/** Nobody has touched the device for hours, so perhaps nobody is there. */
@Composable
fun StillWatchingCard() {
    val controller = LocalContainer.current.playback
    PictureCover {
        Question(stringResource(R.string.still_watching), stringResource(R.string.still_watching_about))
        Answers(
            stringResource(R.string.keep_watching) to { controller.userIsActive(); controller.player.play() },
            stringResource(R.string.close) to controller::stop,
        )
    }
}

/** @param onContinue told whether to ask again in a few minutes */
@Composable
fun ReminderCard(reminder: Reminder, onContinue: (snooze: Boolean) -> Unit, onClose: () -> Unit) {
    PictureCover {
        when (reminder) {
            is Reminder.TakeBreak -> Question(stringResource(R.string.take_break), pluralStringResource(R.plurals.take_break_about, reminder.watchedMin, reminder.watchedMin))
            Reminder.Bedtime -> Question(stringResource(R.string.bedtime_now), stringResource(R.string.bedtime_about))
        }
        Answers(
            stringResource(R.string.keep_watching) to { onContinue(false) },
            stringResource(R.string.ask_in_15) to { onContinue(true) },
            stringResource(R.string.close) to onClose,
        )
    }
}

/** Why the picture stands still. In the small window of the system there is no room for answers. */
@Composable
internal fun PipNotice(state: PlaybackState) {
    val text = when {
        state.error != null -> state.error.text
        state.reminder is Reminder.TakeBreak -> R.string.take_break
        state.reminder == Reminder.Bedtime -> R.string.bedtime_now
        state.stillWatching -> R.string.still_watching
        else -> return
    }
    PictureCover { Text(stringResource(text), color = Color.White, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center) }
}

/** Darkens the picture and keeps touches from reaching it. */
@Composable
private fun PictureCover(content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.8f)).pointerInput(Unit) { detectTapGestures { } },
        Alignment.Center,
    ) {
        FocusKeeper(rememberFocusKeeperState(), page = null, free = LocalMessages.current::asks) {
            // Very large letters need more room than a small picture has.
            Column(
                Modifier.padding(horizontal = 16.dp).verticalScroll(rememberScrollState()).semantics { liveRegion = LiveRegionMode.Polite },
                Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally,
            ) { content() }
        }
    }
}

@Composable
private fun Question(title: String, text: String) {
    Text(title, color = Color.White, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
    Text(text, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
}

/** The first answer is the one most people want. */
@Composable
private fun Answers(vararg answers: Pair<String, () -> Unit>) {
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        answers.forEachIndexed { i, (text, action) ->
            OnPictureButton(text, action, Modifier.startsFocus(i == 0), strong = i == 0)
        }
    }
}
