package io.github.heartsantor.mytube.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SettingsBackupRestore
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.local.PlaylistEntity
import io.github.heartsantor.mytube.ui.HistoryRoute
import io.github.heartsantor.mytube.ui.LibraryRoute
import io.github.heartsantor.mytube.ui.LikedRoute
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.LocalPlaylistRoute
import io.github.heartsantor.mytube.ui.MomentsRoute
import io.github.heartsantor.mytube.ui.OnReselect
import io.github.heartsantor.mytube.ui.SearchRoute
import io.github.heartsantor.mytube.ui.SettingsRoute
import io.github.heartsantor.mytube.ui.WatchTimeRoute
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.CollapsingPage
import io.github.heartsantor.mytube.ui.components.IncognitoIcon
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.MediaGrid
import io.github.heartsantor.mytube.ui.components.NotificationsButton
import io.github.heartsantor.mytube.ui.components.PrimaryButton
import io.github.heartsantor.mytube.ui.components.SearchButton
import io.github.heartsantor.mytube.ui.components.SettingsButton
import io.github.heartsantor.mytube.ui.components.TonalButton
import io.github.heartsantor.mytube.ui.components.TopBar
import io.github.heartsantor.mytube.ui.components.focusFrame
import io.github.heartsantor.mytube.ui.components.fullWidth
import io.github.heartsantor.mytube.ui.components.rememberBarScroll
import io.github.heartsantor.mytube.ui.components.remembersFocus
import io.github.heartsantor.mytube.ui.playlist.NewPlaylistDialog
import io.github.heartsantor.mytube.ui.settings.ImportSheet
import io.github.heartsantor.mytube.ui.settings.OpenLinksHint
import io.github.heartsantor.mytube.ui.settings.OpenedLinks
import io.github.heartsantor.mytube.ui.settings.SettingsPage
import io.github.heartsantor.mytube.ui.settings.rememberImport
import io.github.heartsantor.mytube.ui.settings.rememberOpenedLinks

/** The main page "You": everything the user has watched, liked and saved. */
@Composable
fun LibraryScreen() {
    val container = LocalContainer.current
    val actions = LocalActions.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val model = viewModel { LibraryViewModel(container) }
    val state = model.state.collectAsStateWithLifecycle().value
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val links = rememberOpenedLinks()
    val grid = rememberLazyGridState()
    var creating by remember { mutableStateOf(false) }
    val bar = rememberBarScroll()
    OnReselect(LibraryRoute, grid, bar) {}

    fun removeFromHistory(videoId: String) = container.launch {
        val removed = library.removeFromHistory(videoId)
        messages.show(resources.getQuantityString(R.plurals.removed_from_history, 1, 1), resources.getString(R.string.undo)) {
            container.launch { library.restoreHistory(removed) }
        }
    }

    if (creating) NewPlaylistDialog { creating = false }
    CollapsingPage({
        if (!LocalIsTv.current) {
            TopBar(stringResource(R.string.nav_library)) {
                NotificationsButton()
                SearchButton()
                SettingsButton()
            }
        }
    }, scroll = bar) { top ->
        if (state == null) return@CollapsingPage
        val counts = state.counts
        MediaGrid(state = grid, top = top, minColumnWidth = 400.dp) {
            fullWidth("incognito") { IncognitoSwitch() }
            if (state.isNew) fullWidth("welcome") { Welcome() }
            else if (links == OpenedLinks.NONE && !settings.linkHintClosed) fullWidth("links") { OpenLinksHint() }
            if (state.history.isNotEmpty()) {
                fullWidth("history", bleed = true) { HistoryShelf(state.history, ::removeFromHistory) }
            }
            if (state.playlists.isNotEmpty()) {
                fullWidth("playlists", bleed = true) { PlaylistShelf(state.playlists) { creating = true } }
            }
            item("later") {
                ChoiceRow(
                    stringResource(R.string.watch_later),
                    { actions.open(LocalPlaylistRoute(PlaylistEntity.WATCH_LATER_ID)) },
                    Modifier.remembersFocus("later"),
                    icon = Icons.Outlined.WatchLater,
                    detail = when {
                        counts.watchLater == 0 -> null
                        counts.unwatched == 0 -> stringResource(R.string.all_watched)
                        else -> pluralStringResource(R.plurals.unwatched, counts.unwatched, counts.unwatched)
                    },
                )
            }
            item("liked") {
                ChoiceRow(
                    stringResource(R.string.liked_videos), { actions.open(LikedRoute) }, Modifier.remembersFocus("liked"),
                    icon = Icons.Outlined.ThumbUp,
                    detail = if (counts.liked == 0) null else pluralStringResource(R.plurals.video_count, counts.liked, counts.liked),
                )
            }
            item("moments") {
                ChoiceRow(
                    stringResource(R.string.moments), { actions.open(MomentsRoute) }, Modifier.remembersFocus("moments"),
                    icon = Icons.Outlined.Bookmarks,
                    detail = if (counts.moments == 0) null else pluralStringResource(R.plurals.moment_count, counts.moments, counts.moments),
                )
            }
            // Without a shelf of their own, these two still need a way in.
            if (state.history.isEmpty()) {
                item("open history") {
                    ChoiceRow(
                        stringResource(R.string.history), { actions.open(HistoryRoute) }, Modifier.remembersFocus("history"),
                        icon = Icons.Filled.History,
                    )
                }
            }
            if (state.playlists.isEmpty()) {
                item("create") { ChoiceRow(stringResource(R.string.new_playlist), { creating = true }, icon = Icons.AutoMirrored.Filled.PlaylistAdd) }
            }
            item("time") {
                ChoiceRow(
                    stringResource(R.string.time_watched), { actions.open(WatchTimeRoute) }, Modifier.remembersFocus("time"),
                    icon = Icons.Outlined.BarChart,
                    detail = stringResource(R.string.watched_today, counts.today),
                )
            }
            fullWidth("line") { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
            item("settings") {
                ChoiceRow(
                    stringResource(R.string.nav_settings), { actions.open(SettingsRoute()) }, Modifier.remembersFocus("settings"),
                    icon = Icons.Outlined.Settings,
                )
            }
            item("backup") {
                ChoiceRow(
                    stringResource(SettingsPage.BACKUP.title), { actions.open(SettingsPage.BACKUP.route()) }, Modifier.remembersFocus("backup"),
                    icon = Icons.Outlined.SettingsBackupRestore,
                )
            }
        }
    }
}

/** While it is on, it is the most noticeable thing on the page and says what it does. */
@Composable
private fun IncognitoSwitch() {
    val incognito = LocalContainer.current.settings.incognito
    val on by incognito.collectAsStateWithLifecycle()
    val interaction = remember { MutableInteractionSource() }
    val colors = MaterialTheme.colorScheme
    val content = if (on) colors.inverseOnSurface else colors.onSurface
    Column(Modifier.padding(vertical = 4.dp)) {
        Row(
            Modifier.minimumInteractiveComponentSize().focusFrame(interaction, CircleShape).clip(CircleShape)
                .background(if (on) colors.inverseSurface else colors.surfaceVariant)
                .toggleable(on, interaction, ripple(), role = Role.Switch) { incognito.value = it }
                .heightIn(min = 36.dp).padding(horizontal = 14.dp),
            Arrangement.spacedBy(8.dp),
            Alignment.CenterVertically,
        ) {
            Icon(IncognitoIcon, null, Modifier.size(20.dp), tint = content)
            Text(stringResource(if (on) R.string.incognito_on else R.string.incognito), style = MaterialTheme.typography.labelLarge, color = content)
        }
        if (on) {
            Text(
                stringResource(R.string.incognito_about),
                Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Welcome() {
    val actions = LocalActions.current
    val import = rememberImport("library")
    ImportSheet(import)
    Column(
        Modifier.fillMaxWidth().padding(vertical = 24.dp),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Outlined.VideoLibrary, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            stringResource(R.string.welcome_title),
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(R.string.welcome_text),
            Modifier.padding(horizontal = 16.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        PrimaryButton(stringResource(R.string.find_video), { actions.open(SearchRoute()) }, Modifier.padding(top = 8.dp))
        TonalButton(stringResource(R.string.subs_import), import::showGuide)
    }
}
