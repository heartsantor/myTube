package io.github.heartsantor.mytube.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp

/** Draws a clear frame around the focused element, so a remote user always knows where they are. */
@Composable
fun Modifier.focusFrame(interaction: MutableInteractionSource, shape: Shape, zoom: Float = 1f): Modifier {
    val focused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) zoom else 1f, label = "focus")
    return scale(scale).border(3.dp, if (focused) MaterialTheme.colorScheme.primary else Color.Transparent, shape)
}

/** Clickable by finger, mouse and remote. Long press or the Menu key opens [onLongClick]. */
fun Modifier.cardClickable(shape: Shape, onLongClick: (() -> Unit)? = null, onClick: () -> Unit): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    focusFrame(interaction, shape, zoom = 1.03f)
        .clip(shape)
        .onPreviewKeyEvent { event ->
            val menu = onLongClick != null && event.key == Key.Menu
            if (menu && event.type == KeyEventType.KeyUp) onLongClick()
            menu
        }
        .combinedClickable(
            interactionSource = interaction,
            indication = ripple(),
            onLongClick = onLongClick,
            onClick = onClick,
        )
}

/** The card a screen had the focus on when it was left. */
private class FocusMemory(var key: String) {
    var restoring = key.isNotEmpty()
}

private val LocalFocusMemory = staticCompositionLocalOf<FocusMemory?> { null }

/** Brings a remote user back to the same card after watching a video, if cards use [remembersFocus]. */
@Composable
fun FocusRestorer(content: @Composable () -> Unit) {
    val memory = rememberSaveable(saver = Saver({ it.key }, ::FocusMemory)) { FocusMemory("") }
    CompositionLocalProvider(LocalFocusMemory provides memory, content = content)
}

@Composable
fun Modifier.remembersFocus(key: String): Modifier {
    val memory = LocalFocusMemory.current ?: return this
    val requester = remember { FocusRequester() }
    LaunchedEffect(memory, key) {
        if (memory.restoring && memory.key == key) requester.requestFocus()
    }
    return focusRequester(requester).onFocusChanged {
        if (it.hasFocus) {
            memory.key = key
            memory.restoring = false
        }
    }
}
