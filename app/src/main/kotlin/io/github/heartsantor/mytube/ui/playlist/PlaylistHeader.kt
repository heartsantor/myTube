package io.github.heartsantor.mytube.ui.playlist

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.components.CardShape
import io.github.heartsantor.mytube.ui.components.PrimaryButton
import io.github.heartsantor.mytube.ui.components.TonalButton
import io.github.heartsantor.mytube.ui.components.cardClickable
import io.github.heartsantor.mytube.ui.components.focusFrame
import io.github.heartsantor.mytube.ui.components.remembersFocus
import io.github.heartsantor.mytube.ui.formatSpan
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * What a playlist is and the two ways to play it.
 *
 * @param wide true beside the list instead of above it
 * @param details a line such as "12 videos · 1 hr, 5 min"
 * @param onPlay null as long as there is nothing to play
 * @param buttons smaller [RoundButton]s below the main ones
 */
@Composable
fun PlaylistHeader(
    title: String,
    cover: String?,
    wide: Boolean,
    details: String,
    onPlay: (() -> Unit)?,
    onShuffle: () -> Unit,
    owner: String = "",
    description: String = "",
    buttons: @Composable RowScope.() -> Unit = {},
) {
    Column(Modifier.padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 8.dp)) {
        Box(
            Modifier.align(Alignment.CenterHorizontally).widthIn(max = 340.dp).fillMaxWidth(if (wide) 1f else 0.78f)
                .aspectRatio(16f / 9f).clip(CardShape).background(MaterialTheme.colorScheme.surfaceVariant),
            Alignment.Center,
        ) {
            Icon(Icons.AutoMirrored.Filled.PlaylistPlay, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            if (cover != null) AsyncImage(cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Spacer(Modifier.height(16.dp))
        Text(
            title,
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineSmall,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        if (owner.isNotEmpty()) {
            Text(owner, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (details.isNotEmpty()) {
            Text(
                details, Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (description.isNotEmpty()) Description(description)
        if (onPlay != null) {
            // Very large letters do not fit side by side.
            val perRow = if (LocalDensity.current.fontScale > 1.3f) 1 else 2
            FlowRow(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp), maxItemsInEachRow = perRow) {
                PrimaryButton(stringResource(R.string.play_all), onPlay, Modifier.weight(1f).remembersFocus("play"), Icons.Filled.PlayArrow)
                TonalButton(stringResource(R.string.shuffle), onShuffle, Modifier.weight(1f).remembersFocus("shuffle"), Icons.Filled.Shuffle)
            }
        }
        // The touch area around the circles is moved out, so that they line up with the text.
        Row(Modifier.padding(top = 2.dp).offset(x = (-4).dp), Arrangement.spacedBy(4.dp), content = buttons)
    }
}

/** A few lines of it. Tapping shows the rest. */
@Composable
private fun Description(text: String) {
    var open by rememberSaveable { mutableStateOf(false) }
    var isCut by remember(text) { mutableStateOf(false) }
    Text(
        text,
        Modifier.padding(top = 8.dp).then(if (isCut) Modifier.cardClickable(RoundedCornerShape(4.dp)) { open = !open } else Modifier),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = if (open) Int.MAX_VALUE else 3,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { if (!open) isCut = it.hasVisualOverflow },
    )
}

@Composable
fun RoundButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier.remembersFocus(label).minimumInteractiveComponentSize().focusFrame(interaction, CircleShape).clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(interaction, ripple(), role = Role.Button, onClick = onClick)
            .size(40.dp),
        Alignment.Center,
    ) { Icon(icon, label, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurface) }
}

/** "12 videos · 1 hr, 5 min". */
@Composable
fun playlistDetails(count: Int, seconds: Long): String {
    val length = remember(seconds) { if (seconds > 0) formatSpan(seconds * 1000) else null }
    return listOfNotNull(pluralStringResource(R.plurals.video_count, count, count), length).joinToString(" · ")
}

/** The video in the player, so that lists can mark it. */
@Composable
fun playingVideoId(): String? {
    val playback = LocalContainer.current.playback
    return remember(playback) { playback.state.map { it.video?.id }.distinctUntilChanged() }.collectAsStateWithLifecycle(null).value
}
