package io.github.heartsantor.mytube.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.ui.LocalIsTv
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Short confirmations at the bottom of the screen, optionally with a way back. */
@Stable
class Messages(private val scope: CoroutineScope) {
    val host = SnackbarHostState()
    private var job: Job? = null

    /** A message with a button is on the screen. */
    val asks get() = host.currentSnackbarData?.visuals?.actionLabel != null

    /** A newer message replaces the one on screen, so confirmations never lag behind what the user does. */
    fun show(text: String, action: String? = null, onAction: () -> Unit = {}) {
        job?.cancel()
        job = scope.launch {
            val result = host.showSnackbar(text, action, duration = if (action == null) SnackbarDuration.Short else SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) onAction()
        }
    }
}

/** On a television the button of a message has the focus from the start, because the arrows would not find it. */
@Composable
fun MessageHost(messages: Messages, modifier: Modifier = Modifier) = SnackbarHost(messages.host, modifier) { message ->
    val shape = RoundedCornerShape(8.dp)
    val colors = MaterialTheme.colorScheme
    val action = message.visuals.actionLabel
    if (action == null || !LocalIsTv.current) return@SnackbarHost Snackbar(message, shape = shape, actionColor = colors.primaryContainer)

    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    BackHandler(onBack = message::dismiss)
    Snackbar(
        Modifier.padding(12.dp).onPreviewKeyEvent { event ->
            // Who moves on does not want the button.
            (event.key in ARROWS).also { if (it) message.dismiss() }
        },
        action = { TonalButton(action, message::performAction, Modifier.padding(end = 8.dp).focusRequester(focus)) },
        shape = shape,
        containerColor = colors.surfaceContainerHighest,
        contentColor = colors.onSurface,
    ) { Text(message.visuals.message) }
}

private val ARROWS = setOf(Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown)

val LocalMessages = staticCompositionLocalOf<Messages> { error("No Messages") }
