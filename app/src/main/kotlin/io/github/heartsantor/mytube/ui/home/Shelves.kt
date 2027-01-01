package io.github.heartsantor.mytube.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlaylistRemove
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.WatchedVideo
import io.github.heartsantor.mytube.data.settings.ShortsPlace
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.VideoProgress
import io.github.heartsantor.mytube.ui.HistoryRoute
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.MenuEntry
import io.github.heartsantor.mytube.ui.ShortsRoute
import io.github.heartsantor.mytube.ui.components.AppSheet
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.Shelf
import io.github.heartsantor.mytube.ui.components.ShelfTitle
import io.github.heartsantor.mytube.ui.components.ShortsShelf
import io.github.heartsantor.mytube.ui.visible

/** Started videos, to go on with one tap. */
@Composable
fun UnfinishedShelf(unfinished: List<WatchedVideo>, progress: Map<String, VideoProgress>) {
    val actions = LocalActions.current
    val videos = remember(unfinished) { unfinished.map(WatchedVideo::video) }.visible()
    if (videos.isEmpty()) return
    val remove = rememberRemoval(unfinished)
    Column(Modifier.padding(bottom = 8.dp)) {
        ShelfTitle(stringResource(R.string.continue_watching), { actions.open(HistoryRoute) })
        Shelf(videos, progress, "unfinished", menuEntry = remove)
    }
}

/** The menu entry that takes a video out of "Continue watching", with a way back. */
@Composable
fun rememberRemoval(unfinished: List<WatchedVideo>): (Video) -> MenuEntry? {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    return remember(unfinished, resources) {
        { video ->
            unfinished.find { it.video.id == video.id }?.let { watched ->
                MenuEntry(resources.getString(R.string.home_remove_unfinished), Icons.Outlined.PlaylistRemove) {
                    container.launch { library.setPosition(watched, 0) }
                    messages.show(resources.getString(R.string.home_removed_unfinished), resources.getString(R.string.undo)) {
                        container.launch { library.setPosition(watched, watched.progress.positionMs) }
                    }
                }
            }
        }
    }
}

/** @param shorts null while they are not loaded, which [onNeeded] starts */
@Composable
fun HomeShorts(shorts: List<Video>?, onNeeded: () -> Unit) {
    val actions = LocalActions.current
    var showMenu by rememberSaveable { mutableStateOf(false) }
    if (shorts == null) LaunchedEffect(Unit) { onNeeded() }
    val videos = shorts?.visible(ShortsPlace.HOME)
    if (videos?.isEmpty() == true) return
    if (showMenu) HideShortsSheet { showMenu = false }
    ShortsShelf(videos) { ShelfTitle(stringResource(R.string.nav_shorts), { actions.open(ShortsRoute) }, onMenu = { showMenu = true }) }
}

@Composable
private fun HideShortsSheet(onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val resources = LocalResources.current

    fun hide(places: Set<ShortsPlace>) {
        onDismiss()
        val before = container.settings.current.hideShortsIn
        container.launch { settings.update { it.copy(hideShortsIn = before + places) } }
        messages.show(resources.getString(R.string.home_shorts_hidden), resources.getString(R.string.undo)) {
            container.launch { settings.update { it.copy(hideShortsIn = before) } }
        }
    }
    AppSheet(onDismiss) {
        ChoiceRow(stringResource(R.string.shorts_hide_here), { hide(setOf(ShortsPlace.HOME)) }, icon = Icons.Outlined.VisibilityOff)
        ChoiceRow(stringResource(R.string.shorts_hide_everywhere), { hide(ShortsPlace.entries.toSet()) }, icon = Icons.Outlined.VisibilityOff)
    }
}
