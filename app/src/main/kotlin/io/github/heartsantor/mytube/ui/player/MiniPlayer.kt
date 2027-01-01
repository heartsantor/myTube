package io.github.heartsantor.mytube.ui.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.components.cardClickable

/** Keeps the current video within reach while browsing. */
@Composable
fun MiniPlayer(video: Video, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val controller = LocalContainer.current.playback
    val clock = rememberPlayerClock(controller.player)
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column {
            Row(Modifier.height(60.dp).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).cardClickable(RoundedCornerShape(8.dp), onClick = onOpen),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AsyncImage(
                        video.thumbnail,
                        contentDescription = null,
                        Modifier.aspectRatio(16f / 9f).clip(RoundedCornerShape(6.dp)),
                        contentScale = ContentScale.Crop,
                    )
                    Column(Modifier.padding(horizontal = 10.dp)) {
                        Text(video.title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            video.channelName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
                IconButton({ controller.player.togglePlay() }) {
                    Icon(
                        if (clock.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        stringResource(if (clock.playing) R.string.pause else R.string.play),
                    )
                }
                IconButton(controller::stop) { Icon(Icons.Filled.Close, stringResource(R.string.close)) }
            }
            LinearProgressIndicator(
                { if (clock.durationMs > 0) clock.positionMs.toFloat() / clock.durationMs else 0f },
                Modifier.fillMaxWidth().height(2.dp),
                drawStopIndicator = {},
            )
        }
    }
}
