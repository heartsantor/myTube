package io.github.heartsantor.mytube.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.ui.LocalIsTv
import kotlinx.coroutines.delay

/**
 * Lets a finger push a row away to the left. It is only a shortcut: the row also needs a menu entry
 * that removes it, for everybody who does not know or cannot use the gesture.
 */
@Composable
fun SwipeToRemove(onRemove: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable () -> Unit) {
    if (LocalIsTv.current) return Box(modifier) { content() }
    // Not saved, because a row that comes back with "Undo" has to start at its place again.
    val state = remember { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, positionalThreshold = { it * 0.4f }) }
    val moved by remember { derivedStateOf { state.dismissDirection != SwipeToDismissBoxValue.Settled } }
    val remove by rememberUpdatedState(onRemove)
    LaunchedEffect(state.settledValue) {
        if (state.settledValue == SwipeToDismissBoxValue.Settled) return@LaunchedEffect
        remove()
        // Normally the row is gone by now. One that is still in the list must not stay invisible.
        delay(1_000)
        state.reset()
    }
    SwipeToDismissBox(
        state,
        backgroundContent = {
            if (moved) {
                Box(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(horizontal = 24.dp),
                    Alignment.CenterEnd,
                ) { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.onSurface) }
            }
        },
        modifier,
        enableDismissFromStartToEnd = false,
        gesturesEnabled = enabled,
    ) { Box(Modifier.background(MaterialTheme.colorScheme.background)) { content() } }
}
