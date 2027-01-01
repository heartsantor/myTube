package io.github.heartsantor.mytube.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.ClosedCaptionOff
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.player.PlaybackState
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.components.IncognitoIcon
import io.github.heartsantor.mytube.ui.components.WhileIncognito
import io.github.heartsantor.mytube.ui.components.startsFocus

/** Everything in one reachable block at the lower edge: with a remote, distance costs presses. */
@Composable
fun TvControls(state: PlaybackState, clock: PlayerClock, ui: PlayerUi, settings: Settings, marks: SeekMarks) {
    val controller = LocalContainer.current.playback
    val player = controller.player
    val video = state.video ?: return
    val actions = LocalActions.current

    Box(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 28.dp)) {
        TimeOfDay(clock, Modifier.align(Alignment.TopEnd))
        Column(Modifier.align(Alignment.BottomStart), Arrangement.spacedBy(6.dp)) {
            Text(video.title, color = Color.White, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Text(video.channelName, color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodyLarge)
                state.marks.label?.let { Text(stringResource(it.text), color = Color.White, style = MaterialTheme.typography.bodyLarge) }
                TimeAndChapter(state, clock, ui)
            }
            SeekBar(clock, marks, ui, settings.seekStepSec * 1000L)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                PlayerButton(Icons.Filled.SkipPrevious, R.string.previous, { ui.touch(); controller.previous() }, size = 52.dp)
                PlayerButton(
                    icon = when {
                        clock.ended -> Icons.Filled.Replay
                        clock.playing -> Icons.Filled.Pause
                        else -> Icons.Filled.PlayArrow
                    },
                    label = if (clock.playing) R.string.pause else R.string.play,
                    onClick = { ui.touch(); controller.togglePlay() },
                    modifier = Modifier.startsFocus(),
                    size = 60.dp,
                    iconSize = 36.dp,
                )
                PlayerButton(Icons.Filled.SkipNext, R.string.next, { ui.touch(); controller.next() }, size = 52.dp)
                if (clock.isLive && !clock.atLiveEdge) OnPictureButton(stringResource(R.string.go_to_live), { ui.touch(); controller.goLive() })
                val highlight = marks.highlightMs
                val isAhead by remember(highlight, clock) { derivedStateOf { highlight != null && highlight > clock.positionMs } }
                if (highlight != null && isAhead) {
                    OnPictureButton(stringResource(R.string.jump_to_highlight), { ui.touch(); ui.take(Jump(highlight), controller) })
                }
                Spacer(Modifier.weight(1f))
                WhileIncognito { onClick -> PlayerButton(IncognitoIcon, R.string.incognito_on, onClick, tint = MaterialTheme.colorScheme.primary) }
                LikeButtons(video, onPicture = true)
                PlayerButton(Icons.AutoMirrored.Filled.PlaylistAdd, R.string.save, { actions.save(video) })
                if (state.details?.chapters?.isNotEmpty() == true) {
                    PlayerButton(Icons.AutoMirrored.Filled.List, R.string.chapters, { ui.open(Panel.CHAPTERS) })
                }
                if (state.queue.size > 1) PlayerButton(Icons.AutoMirrored.Filled.PlaylistPlay, R.string.queue, { ui.open(Panel.QUEUE) })
                if (!settings.hideRelated) PlayerButton(Icons.Outlined.VideoLibrary, R.string.related, { ui.open(Panel.RELATED) })
                ConversationButtons(state, ui)
                PlayerButton(Icons.Outlined.Description, R.string.description, { ui.open(Panel.DESCRIPTION) })
                if (state.tracks.subtitles.isNotEmpty()) {
                    PlayerButton(if (state.hasCaptionsOn) Icons.Filled.ClosedCaption else Icons.Outlined.ClosedCaptionOff, R.string.subtitles, { ui.settingsPage = SettingsPage.CAPTIONS })
                }
                PlayerButton(Icons.Outlined.HighQuality, R.string.quality, { ui.settingsPage = SettingsPage.QUALITY })
                if (!clock.isLive) PlayerButton(Icons.Outlined.Speed, R.string.speed, { ui.settingsPage = SettingsPage.SPEED })
                PlayerButton(Icons.Outlined.Settings, R.string.nav_settings, { ui.settingsPage = SettingsPage.MAIN })
            }
        }
    }
}
