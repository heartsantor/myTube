package io.github.heartsantor.mytube.ui.playlist

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.components.RoundIconButton
import io.github.heartsantor.mytube.ui.components.focusFrame

/** Narrows down the list on the same page while the user types. */
@Composable
fun SearchField(query: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, readOnly: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val focus = LocalFocusManager.current
    val isTv = LocalIsTv.current
    BasicTextField(
        query,
        onChange,
        modifier,
        readOnly = readOnly,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        // The results are already there; only the keyboard is in the way. A remote goes on to them.
        keyboardActions = KeyboardActions(onSearch = { if (isTv) focus.moveFocus(FocusDirection.Down) else focus.clearFocus() }),
        interactionSource = interaction,
        cursorBrush = SolidColor(colors.onSurface),
    ) { text ->
        Row(
            Modifier.fillMaxWidth().focusFrame(interaction, CircleShape).background(colors.surfaceVariant, CircleShape)
                .heightIn(min = 48.dp).padding(start = 16.dp),
            Arrangement.spacedBy(12.dp),
            Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Search, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant, maxLines = 1)
                text()
            }
            if (query.isNotEmpty()) {
                RoundIconButton(Icons.Filled.Close, stringResource(R.string.clear), { onChange("") }, size = 20.dp)
            }
        }
    }
}

/** Takes the place of the bar at the top while the list is being searched. */
@Composable
fun SearchBar(query: String, onChange: (String) -> Unit, hint: String, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    // Somebody who comes back from one of the results does not want the keyboard again.
    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
    BackHandler(onBack = onClose)
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(start = 4.dp, top = 4.dp, end = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A remote has a key for it.
        if (!LocalIsTv.current) RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), onClose)
        SearchField(query, onChange, hint, Modifier.weight(1f).focusRequester(focus))
    }
}

/** Calls [action] when a list shows the results for another [request], but not when it only comes back on the screen. */
@Composable
fun OnNewResults(request: Any?, action: () -> Unit) {
    var last by remember { mutableStateOf(request) }
    LaunchedEffect(request) {
        if (request != last) action()
        last = request
    }
}
