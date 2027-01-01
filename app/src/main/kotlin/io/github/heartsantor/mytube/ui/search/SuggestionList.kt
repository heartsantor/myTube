package io.github.heartsantor.mytube.ui.search

import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.NorthWest
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.ConfirmDialog
import io.github.heartsantor.mytube.ui.components.RoundIconButton
import io.github.heartsantor.mytube.ui.components.TonalButton
import io.github.heartsantor.mytube.ui.components.cardClickable

/** What could be meant, while the user types. With nothing typed, the latest searches. */
@Composable
fun SuggestionList(
    suggestions: List<Suggestion>,
    typed: String,
    /** Opens the link that was copied in another app, null when there is none. */
    onOpenCopied: (() -> Unit)?,
    onSearch: (String) -> Unit,
    /** Puts the words into the field, so that more can be added. */
    onFill: (String) -> Unit,
    onForget: (String) -> Unit,
    onForgetAll: () -> Unit,
) {
    val isLatest = typed.isBlank()
    val list = rememberLazyListState()
    val keyboard = LocalSoftwareKeyboardController.current
    val dragged by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged) { if (dragged) keyboard?.hide() }

    var managing by rememberSaveable { mutableStateOf(false) }
    var forgetting by rememberSaveable { mutableStateOf<String?>(null) }
    var forgettingAll by rememberSaveable { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize(), list) {
        if (isLatest && onOpenCopied != null) {
            item("copied") { ChoiceRow(stringResource(R.string.search_open_copied), onOpenCopied, icon = Icons.Filled.Link) }
        }
        if (isLatest && suggestions.isNotEmpty()) {
            item("latest") {
                LatestHeader(managing, onManage = { managing = it }, onForgetAll = { forgettingAll = true })
            }
        }
        // No keys: with them, the list would follow a suggestion that better ones have pushed down.
        items(suggestions, contentType = { "suggestion" }) { suggestion ->
            val remove = isLatest && managing
            SuggestionRow(
                text = withTypedPart(suggestion.text, typed),
                icon = if (suggestion.stored) Icons.Filled.History else Icons.Filled.Search,
                onClick = { onSearch(suggestion.text) },
                onLongClick = if (suggestion.stored) ({ forgetting = suggestion.text }) else null,
                actionIcon = if (remove) Icons.Filled.Close else Icons.Filled.NorthWest,
                actionLabel = stringResource(if (remove) R.string.search_forget_one else R.string.search_fill_in, suggestion.text),
                onAction = { if (remove) onForget(suggestion.text) else onFill(suggestion.text) },
            )
        }
    }
    forgetting?.let { words ->
        ConfirmDialog(
            stringResource(R.string.search_forget_confirm, words),
            stringResource(R.string.remove),
            onDismiss = { forgetting = null },
        ) { onForget(words) }
    }
    if (forgettingAll) {
        ConfirmDialog(
            stringResource(R.string.clear_searches_confirm),
            stringResource(R.string.delete),
            onDismiss = { forgettingAll = false },
        ) {
            managing = false
            onForgetAll()
        }
    }
}

@Composable
private fun LatestHeader(managing: Boolean, onManage: (Boolean) -> Unit, onForgetAll: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.search_latest),
            Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (managing) TonalButton(stringResource(R.string.search_forget_all), onForgetAll)
        TonalButton(stringResource(if (managing) R.string.done else R.string.search_manage), { onManage(!managing) })
    }
}

@Composable
private fun SuggestionRow(
    text: AnnotatedString,
    icon: ImageVector,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    actionIcon: ImageVector,
    actionLabel: String,
    onAction: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).cardClickable(RoundedCornerShape(8.dp), onLongClick, onClick)
                .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
            Arrangement.spacedBy(16.dp),
            Alignment.CenterVertically,
        ) {
            Icon(icon, null, Modifier.size(24.dp), tint = colors.onSurfaceVariant)
            Text(text, style = MaterialTheme.typography.bodyLarge, color = colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        RoundIconButton(actionIcon, actionLabel, onAction, size = 20.dp, tint = colors.onSurfaceVariant)
    }
}

/** The eye looks for what is new, so that part is the stronger one. */
private fun withTypedPart(suggestion: String, typed: String): AnnotatedString {
    val length = typedLength(suggestion, typed)
    if (length == 0) return AnnotatedString(suggestion)
    return AnnotatedString(
        suggestion,
        listOf(AnnotatedString.Range(SpanStyle(fontWeight = FontWeight.Bold), length, suggestion.length)),
    )
}
