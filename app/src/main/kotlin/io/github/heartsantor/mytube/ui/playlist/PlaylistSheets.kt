package io.github.heartsantor.mytube.ui.playlist

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TextSnippet
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.local.PlaylistSort
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.ui.MenuEntry
import io.github.heartsantor.mytube.ui.components.AppSheet
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.PlainButton
import io.github.heartsantor.mytube.ui.components.shareLink

/** For a remote and for everybody who cannot drag. */
fun moveEntries(index: Int, last: Int, resources: Resources, move: (to: Int) -> Unit): List<MenuEntry> = buildList {
    fun entry(@StringRes label: Int, icon: ImageVector, to: Int) {
        if (to in 0..last && to != index) add(MenuEntry(resources.getString(label), icon) { move(to) })
    }
    entry(R.string.move_up, Icons.Filled.KeyboardArrowUp, index - 1)
    entry(R.string.move_down, Icons.Filled.KeyboardArrowDown, index + 1)
    entry(R.string.move_to_top, Icons.Filled.VerticalAlignTop, 0)
    entry(R.string.move_to_bottom, Icons.Filled.VerticalAlignBottom, last)
}

@Composable
fun SortSheet(current: PlaylistSort, onDismiss: () -> Unit, onSort: (PlaylistSort) -> Unit) {
    AppSheet(onDismiss, stringResource(R.string.sort_by)) {
        PlaylistSort.entries.forEach { sort ->
            ChoiceRow(
                stringResource(sort.label),
                { onSort(sort); onDismiss() },
                selected = sort == current,
                detail = if (sort == PlaylistSort.MANUAL) stringResource(R.string.sort_manual_about) else null,
            )
        }
    }
}

val PlaylistSort.label: Int
    @StringRes get() = when (this) {
        PlaylistSort.MANUAL -> R.string.sort_manual
        PlaylistSort.ADDED_NEWEST -> R.string.sort_added_newest
        PlaylistSort.ADDED_OLDEST -> R.string.sort_added_oldest
        PlaylistSort.PUBLISHED_NEWEST -> R.string.sort_published_newest
        PlaylistSort.PUBLISHED_OLDEST -> R.string.sort_published_oldest
        PlaylistSort.POPULAR -> R.string.sort_popular
        PlaylistSort.TITLE -> R.string.sort_title
        PlaylistSort.SHORTEST -> R.string.sort_shortest
    }

/** An own playlist exists only on this device, so its videos are what can be shared. */
@Composable
fun ShareSheet(name: String, videos: List<Video>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    fun share(text: String) {
        onDismiss()
        shareLink(context, name, text)
    }
    AppSheet(onDismiss, stringResource(R.string.share_playlist)) {
        ChoiceRow(
            stringResource(R.string.share_as_link),
            { share(temporaryPlaylistUrl(videos)) },
            icon = Icons.Outlined.Link,
            detail = if (videos.size > LINK_LIMIT) stringResource(R.string.share_as_link_first, LINK_LIMIT, videos.size)
            else stringResource(R.string.share_as_link_about),
        )
        ChoiceRow(
            stringResource(R.string.share_as_text),
            { share(playlistAsText(name, videos)) },
            icon = Icons.AutoMirrored.Outlined.TextSnippet,
            detail = if (videos.size > TEXT_LIMIT) stringResource(R.string.share_as_text_first, TEXT_LIMIT, videos.size)
            else stringResource(R.string.share_as_text_about),
        )
    }
}

/** What an own playlist is called and what it is about. */
@Composable
fun PlaylistDialog(name: String, description: String, onDismiss: () -> Unit, onSave: (name: String, description: String) -> Unit) {
    var newName by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(name, TextRange(name.length))) }
    var newDescription by rememberSaveable { mutableStateOf(description) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.playlist_edit)) },
        text = {
            // The keyboard leaves little room for both on a small phone.
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    newName, { newName = it }, Modifier.fillMaxWidth().focusRequester(focus),
                    label = { Text(stringResource(R.string.playlist_name)) },
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                    singleLine = true,
                )
                OutlinedTextField(
                    newDescription, { newDescription = it }, Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.description)) },
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
                    minLines = 2, maxLines = 6,
                )
            }
        },
        confirmButton = {
            PlainButton(stringResource(R.string.save), { onSave(newName.text, newDescription); onDismiss() }, enabled = newName.text.isNotBlank())
        },
        dismissButton = { PlainButton(stringResource(R.string.cancel), onDismiss) },
    )
}
