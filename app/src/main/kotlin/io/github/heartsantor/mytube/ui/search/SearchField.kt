package io.github.heartsantor.mytube.ui.search

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.components.IncognitoMark
import io.github.heartsantor.mytube.ui.components.RoundIconButton
import io.github.heartsantor.mytube.ui.components.focusFrame

/** The field at the top of the page, with the way back on its left and the microphone on its right. */
@Composable
fun SearchBar(
    text: TextFieldValue,
    /** False while the results for [text] are shown. */
    editing: Boolean,
    onEdit: (TextFieldValue) -> Unit,
    onSubmit: (String) -> Unit,
    onBack: () -> Unit,
    hint: String = stringResource(R.string.search_hint),
    /** Leads to the field. */
    focus: FocusRequester = remember { FocusRequester() },
    /** Buttons for the words in the field. */
    buttons: @Composable () -> Unit = {},
) {
    val isTv = LocalIsTv.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (!isTv) IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
        SearchField(text, hint, editing, onEdit, onSubmit, focus, Modifier.weight(1f))
        IncognitoMark()
        buttons()
        VoiceButton(onSubmit)
    }
}

/**
 * While nobody types, this is only a picture of a text field. A real one would take the focus whenever nothing
 * else has it, and the keyboard would open when somebody with a remote just passes by.
 */
@Composable
private fun SearchField(
    text: TextFieldValue,
    hint: String,
    editing: Boolean,
    onEdit: (TextFieldValue) -> Unit,
    onSubmit: (String) -> Unit,
    focus: FocusRequester,
    modifier: Modifier,
) {
    val isTv = LocalIsTv.current
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    /** With a remote, the keyboard opens when the field is pressed. On a touch screen it is there from the start. */
    var pressed by remember { mutableStateOf(!isTv) }
    var submitted by remember { mutableStateOf(false) }
    val typing = editing && pressed

    LaunchedEffect(Unit) { if (isTv && editing) focus.requestFocus() }
    LaunchedEffect(typing) {
        // After a search the focus stays here, although the real text field is gone.
        if (typing || isTv && submitted) focus.requestFocus()
        submitted = false
    }

    fun type(value: TextFieldValue) {
        pressed = true
        onEdit(value)
    }
    Row(
        modifier.focusFrame(interaction, CircleShape).clip(CircleShape).background(colors.surfaceVariant)
            .heightIn(min = if (isTv) 56.dp else 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isTv) Icon(Icons.Filled.Search, null, Modifier.padding(start = 20.dp).size(24.dp), tint = colors.onSurfaceVariant)
        val field = Modifier.weight(1f).focusRequester(focus)
        if (typing) {
            TypingField(
                text, hint, onEdit,
                onSubmit = {
                    submitted = it.isNotBlank()
                    onSubmit(it)
                },
                onLeave = { if (isTv) pressed = false },
                interaction, field,
            )
        } else {
            Box(
                field
                    .clickable(interaction, null, onClickLabel = stringResource(R.string.search_edit)) { type(atEnd(text.text)) }
                    .heightIn(min = 48.dp).padding(horizontal = 16.dp),
                Alignment.CenterStart,
            ) { if (text.text.isEmpty()) FieldText(hint, isHint = true) else FieldText(text.text) }
        }
        if (text.text.isNotEmpty()) {
            RoundIconButton(Icons.Filled.Close, stringResource(R.string.clear), { type(TextFieldValue()) })
        }
    }
}

@Composable
private fun TypingField(
    text: TextFieldValue,
    hint: String,
    onChange: (TextFieldValue) -> Unit,
    onSubmit: (String) -> Unit,
    onLeave: () -> Unit,
    interaction: MutableInteractionSource,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    var wasFocused by remember { mutableStateOf(false) }
    BasicTextField(
        text,
        onChange,
        modifier.onFocusChanged {
            if (wasFocused && !it.isFocused) onLeave()
            wasFocused = it.isFocused
        },
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit(text.text) }),
        interactionSource = interaction,
        cursorBrush = SolidColor(colors.onSurface),
    ) { field ->
        Box(Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp), Alignment.CenterStart) {
            if (text.text.isEmpty()) FieldText(hint, isHint = true)
            field()
        }
    }
}

@Composable
private fun FieldText(text: String, isHint: Boolean = false) = Text(
    text,
    style = MaterialTheme.typography.bodyLarge,
    color = if (isHint) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
)

/** Missing on devices that cannot recognise speech. */
@Composable
private fun VoiceButton(onResult: (String) -> Unit) {
    val packages = LocalContext.current.packageManager
    val listen = remember {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
    }
    val isPossible = remember { listen.resolveActivity(packages) != null }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(onResult)
        }
    }
    if (!isPossible) return
    RoundIconButton(Icons.Filled.Mic, stringResource(R.string.voice_search), {
        try {
            launcher.launch(listen)
        } catch (_: ActivityNotFoundException) {
            // It was removed a moment ago. Typing still works.
        }
    })
}

/** The cursor stands where somebody would go on writing. */
internal fun atEnd(text: String) = TextFieldValue(text, TextRange(text.length))
