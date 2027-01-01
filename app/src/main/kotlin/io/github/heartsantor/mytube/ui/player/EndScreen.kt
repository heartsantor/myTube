package io.github.heartsantor.mytube.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.player.PlaybackState
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.components.FocusKeeper
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.cardClickable
import io.github.heartsantor.mytube.ui.components.rememberFocusKeeperState
import io.github.heartsantor.mytube.ui.components.startsFocus
import io.github.heartsantor.mytube.ui.formatDuration
import io.github.heartsantor.mytube.ui.visible

/** The way out while the controls are not there. */
@Composable
internal fun PictureBackButton(fullscreen: Boolean, onBack: () -> Unit) {
    if (LocalIsTv.current) return
    val corner = if (fullscreen) Modifier.windowInsetsPadding(WindowInsets.safeDrawing) else Modifier
    PlayerButton(Icons.Filled.KeyboardArrowDown, if (fullscreen) R.string.exit_fullscreen else R.string.minimize, onBack, corner, iconSize = 30.dp)
}

/** What to do when a video is over and nothing follows by itself: see it again or choose another one. */
@Composable
fun EndScreen(state: PlaybackState, settings: Settings, fullscreen: Boolean, onBack: () -> Unit) {
    val controller = LocalContainer.current.playback
    val play = rememberPlaySuggestion()
    val details = state.details
    // The author's own choice comes first.
    val videos = if (settings.hideRelated) emptyList()
    else (details?.extras?.endScreen.orEmpty() + details?.related.orEmpty()).distinctBy { it.id }.visible().take(10)

    FocusKeeper(
        rememberFocusKeeperState(), page = null, Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.75f)),
        free = LocalMessages.current::asks,
    ) {
        PictureBackButton(fullscreen, onBack)
        Column(
            Modifier.fillMaxSize().padding(top = if (fullscreen) 24.dp else 8.dp, bottom = 8.dp),
            Arrangement.spacedBy(if (fullscreen) 24.dp else 10.dp, Alignment.CenterVertically),
            Alignment.CenterHorizontally,
        ) {
            OnPictureButton(stringResource(R.string.watch_again), controller::resume, Modifier.startsFocus(), strong = true)
            LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = if (LocalIsTv.current) 32.dp else 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(videos, key = { it.id }) { video ->
                    val shape = RoundedCornerShape(8.dp)
                    Column(
                        Modifier.width(if (fullscreen) 220.dp else 136.dp)
                            .cardClickable(shape) { play(video) },
                        Arrangement.spacedBy(4.dp),
                    ) {
                        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(shape).background(Color.DarkGray)) {
                            AsyncImage(video.thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            if (video.durationSec > 0) {
                                Text(
                                    formatDuration(video.durationSec),
                                    Modifier.align(Alignment.BottomEnd).padding(4.dp).background(OnPictureFill, RoundedCornerShape(4.dp)).padding(horizontal = 4.dp),
                                    color = Color.White, style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                        Text(
                            video.title, color = Color.White, style = MaterialTheme.typography.labelMedium,
                            maxLines = if (fullscreen) 2 else 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
