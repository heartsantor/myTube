package io.github.heartsantor.mytube.ui.shorts

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.player.ShortsPlayers
import io.github.heartsantor.mytube.ui.formatMillis
import io.github.heartsantor.mytube.ui.player.PlayerClock

/** A thin line at the lower edge. Under a finger it grows and tells the time; [detectShortsSwipes] watches the finger. */
@Composable
internal fun ShortsProgress(clock: PlayerClock, ui: ShortsUi, players: ShortsPlayers, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    val thickness by animateDpAsState(if (ui.scrubbing) 8.dp else 2.dp, label = "line")
    val label = stringResource(R.string.seek_bar)
    // For a screen reader once per second is enough.
    val second by remember(clock) { derivedStateOf { clock.positionMs / 1000 } }
    val time = stringResource(R.string.shorts_position, formatMillis(second * 1000), formatMillis(clock.durationMs))
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        if (ui.scrubbing) {
            Text(
                stringResource(R.string.shorts_position, formatMillis(ui.scrubMs), formatMillis(clock.durationMs)),
                style = MaterialTheme.typography.headlineSmall.onPicture(), fontWeight = FontWeight.Bold,
            )
        }
        Canvas(
            Modifier.fillMaxWidth().height(8.dp).semantics {
                contentDescription = label
                stateDescription = time
                progressBarRangeInfo = ProgressBarRangeInfo(clock.fraction(second * 1000), 0f..1f)
                setProgress { part -> players.seekTo((part * clock.durationMs).toLong()); true }
            },
        ) {
            val line = Size(size.width, thickness.toPx())
            val top = size.height - line.height
            drawRect(Color.White.copy(alpha = 0.35f), Offset(0f, top), line)
            val part = clock.fraction(if (ui.scrubbing) ui.scrubMs else clock.positionMs)
            drawRect(color, Offset(0f, top), line.copy(width = line.width * part))
        }
    }
}
