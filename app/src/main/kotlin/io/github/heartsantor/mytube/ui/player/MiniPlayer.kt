package io.github.heartsantor.mytube.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.player.PlaybackState
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.components.RoundIconButton
import io.github.heartsantor.mytube.ui.components.focusFrame

/** What stands next to the picture in the small bar. The picture itself belongs to [PlayerHost]. */
@Composable
internal fun MiniPlayer(state: PlaybackState, clock: PlayerClock, onOpen: () -> Unit, onClose: () -> Unit, active: Boolean) {
    val video = state.video ?: return
    val error = state.error
    val controller = LocalContainer.current.playback
    val interaction = remember { MutableInteractionSource() }
    Box(Modifier.fillMaxSize().focusGroup()) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .focusFrame(interaction, RoundedCornerShape(8.dp))
                    .clickable(interaction, ripple(), enabled = active, onClick = onOpen)
                    // The buttons have space around their signs, and on a small phone every letter of the title counts.
                    .padding(start = 12.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    video.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (error != null) stringResource(error.text) else video.channelName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            RoundIconButton(
                if (clock.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                stringResource(if (clock.playing) R.string.pause else R.string.play),
                controller::togglePlay,
                enabled = active,
            )
            if (state.hasNext) RoundIconButton(Icons.Filled.SkipNext, stringResource(R.string.next), controller::next, enabled = active)
            RoundIconButton(Icons.Filled.Close, stringResource(R.string.close), onClose, enabled = active)
        }
        LinearProgressIndicator(
            { if (clock.durationMs > 0) clock.positionMs.toFloat() / clock.durationMs else 0f },
            Modifier.fillMaxWidth().height(2.dp).align(Alignment.BottomStart),
            color = MaterialTheme.colorScheme.primary,
            trackColor = Color.Transparent,
            drawStopIndicator = {},
        )
    }
}
