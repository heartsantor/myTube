package io.github.heartsantor.mytube.ui.playlist

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.QueuePlayNext
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.TonalButton

/** What is ticked in a list, for doing the same with all of it at once. */
@Stable
class Selection {
    private var ids by mutableStateOf<Set<String>?>(null)

    val active get() = ids != null

    operator fun contains(id: String) = ids?.contains(id) == true

    fun start(vararg first: String) {
        ids = first.toSet()
    }

    fun toggle(id: String) {
        ids = ids?.let { if (id in it) it - id else it + id }
    }

    /** Ticks all of [shown], or none of them if they already are. Ticks outside of a search or filter stay. */
    fun toggleAll(shown: Collection<String>) {
        ids = ids?.let { if (it.containsAll(shown)) it - shown.toSet() else it + shown }
    }

    fun end() {
        ids = null
    }
}

/** The place of a tick beside a row, as wide as the handle for moving it. */
val SelectionMarkSize = Modifier.size(48.dp, 72.dp)

/** The tick beside a row. Whether the row is selected is something the row itself tells a screen reader. */
@Composable
fun SelectionMark(selected: Boolean, onToggle: () -> Unit, modifier: Modifier) {
    // With a remote the row does the same, and a second stop per row would only slow people down.
    Box(modifier.focusProperties { canFocus = false }.clickable(onClick = onToggle).clearAndSetSemantics { }, Alignment.Center) {
        Checkbox(selected, onCheckedChange = null)
    }
}

/**
 * Takes the place of the bar at the top while videos or channels are being ticked.
 *
 * @param count how many are ticked
 * @param shown the ids of those in the list, for ticking all of them
 */
@Composable
fun SelectionBar(count: Int, shown: Collection<String>, selection: Selection) {
    BackHandler(onBack = selection::end)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).background(MaterialTheme.colorScheme.background).padding(start = 4.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(selection::end) { Icon(Icons.Filled.Close, stringResource(R.string.stop_selecting)) }
        Text(
            if (count == 0) stringResource(R.string.tap_to_select) else pluralStringResource(R.plurals.selected, count, count),
            Modifier.weight(1f).padding(horizontal = 12.dp).semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        if (shown.isNotEmpty()) {
            val all = shown.all(selection::contains)
            TonalButton(stringResource(if (all) R.string.select_none else R.string.select_all), { selection.toggleAll(shown) })
        }
    }
}

/** What can be done with the ticked [videos]. */
@Composable
fun SelectionActions(
    videos: List<Video>,
    onRemove: () -> Unit,
    onDone: () -> Unit,
    /** The playlist the videos are in, which makes no sense as a place to copy them to. */
    playlistId: Long? = null,
) {
    val playback = LocalContainer.current.playback
    val messages = LocalMessages.current
    val resources = LocalResources.current
    var saving by remember { mutableStateOf(false) }

    fun done(message: Int) {
        messages.show(resources.getQuantityString(message, videos.size, videos.size))
        onDone()
    }

    if (saving) PlaylistChooser(videos, { saving = false }, onSaved = onDone, except = playlistId)
    SelectionButtons {
        val enabled = videos.isNotEmpty()
        SelectionButton(Icons.Filled.QueuePlayNext, stringResource(R.string.play_next), enabled) {
            // Each one goes right behind the running video, so the last one has to come first. Without one, there is no queue yet.
            if (playback.state.value.video == null) playback.addToQueue(videos) else videos.asReversed().forEach(playback::playNext)
            done(R.plurals.videos_play_next)
        }
        SelectionButton(Icons.AutoMirrored.Filled.QueueMusic, stringResource(R.string.add_to_queue), enabled) {
            playback.addToQueue(videos)
            done(R.plurals.videos_added_to_queue)
        }
        SelectionButton(Icons.AutoMirrored.Filled.PlaylistAdd, stringResource(R.string.add_to_playlist), enabled) { saving = true }
        SelectionButton(Icons.Outlined.Delete, stringResource(R.string.remove), enabled) {
            onRemove()
            onDone()
        }
    }
}

/** The bar at the bottom while something is being ticked. */
@Composable
fun SelectionButtons(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 4.dp), content = content)

@Composable
fun RowScope.SelectionButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f).clickable(enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.4f)
            .heightIn(min = 60.dp).padding(horizontal = 4.dp, vertical = 8.dp),
        Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurface)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
    }
}
