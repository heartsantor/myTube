package io.github.heartsantor.mytube.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R

/** One line of a menu or of a list to choose from. [selected] is null in a menu, where nothing can be chosen for good. */
@Composable
fun ChoiceRow(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    selected: Boolean? = null,
    detail: String? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val action = if (selected == null) Modifier.clickable(interaction, ripple(), role = Role.Button, onClick = onClick)
    else Modifier.selectable(selected, interaction, ripple(), role = Role.RadioButton, onClick = onClick)
    SheetRow(text, detail, icon, interaction, modifier.startsFocus(selected == true), action) {
        if (selected == true) Icon(Icons.Filled.Check, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurface)
    }
}

/** One of several things that can be on at the same time. */
@Composable
fun CheckRow(text: String, checked: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, detail: String? = null, enabled: Boolean = true) {
    val interaction = remember { MutableInteractionSource() }
    val action = Modifier.toggleable(checked, interaction, ripple(), enabled, Role.Checkbox) { onClick() }
    SheetRow(text, detail, icon = null, interaction, modifier, action) { Checkbox(checked, onCheckedChange = null, enabled = enabled) }
}

@Composable
private fun SheetRow(
    text: String,
    detail: String?,
    icon: ImageVector?,
    interaction: MutableInteractionSource,
    modifier: Modifier,
    action: Modifier,
    trailing: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier.fillMaxWidth().focusFrame(interaction, shape).clip(shape).then(action)
            .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurface)
        Column(Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        trailing()
    }
}

@Composable
fun ConfirmDialog(text: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(text) },
        confirmButton = {
            PlainButton(confirm, { onConfirm(); onDismiss() })
        },
        dismissButton = { PlainButton(stringResource(R.string.cancel), onDismiss) },
    )
}

@Composable
fun TextDialog(
    title: String,
    label: String,
    initial: String = "",
    allowEmpty: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    // The cursor stands where somebody would go on writing.
    var value by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(initial, TextRange(initial.length))) }
    val isComplete = allowEmpty || value.text.isNotBlank()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    fun confirm() {
        onConfirm(value.text.trim())
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value, { value = it }, Modifier.focusRequester(focus),
                label = { Text(label) },
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions { if (isComplete) confirm() },
                singleLine = true,
            )
        },
        confirmButton = {
            PlainButton(stringResource(R.string.save), ::confirm, enabled = isComplete)
        },
        dismissButton = { PlainButton(stringResource(R.string.cancel), onDismiss) },
    )
}
