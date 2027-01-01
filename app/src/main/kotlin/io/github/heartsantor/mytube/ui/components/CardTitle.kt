package io.github.heartsantor.mytube.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.ui.LocalContainer
import kotlinx.coroutines.delay

/**
 * The title of a video on a card, or the one from volunteers when the user wants calmer titles. That is only asked for
 * once somebody stays at the card, and not for everything that scrolls by.
 */
@Composable
fun CardTitle(video: Video, style: TextStyle, color: Color = MaterialTheme.colorScheme.onSurface) {
    val container = LocalContainer.current
    val plain = remember { container.settings.current.deArrow }
    val better = remember(video.id) { mutableStateOf(container.deArrow.takeIf { plain }?.known(video.id)) }
    if (plain) LaunchedEffect(better) {
        if (better.value != null) return@LaunchedEffect
        delay(SCROLLS_BY_MS)
        better.value = container.deArrow.branding(video.id)
    }
    Text(
        better.value?.title ?: video.title,
        style = style,
        color = color,
        // With room for the longest title, the list does not jump when a shorter or longer one arrives.
        minLines = if (plain) 2 else 1,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

private const val SCROLLS_BY_MS = 300L
