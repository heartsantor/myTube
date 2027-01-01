package io.github.heartsantor.mytube.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.MenuEntry
import io.github.heartsantor.mytube.ui.SearchRoute
import io.github.heartsantor.mytube.ui.components.CardShape
import io.github.heartsantor.mytube.ui.components.CollapsingPage
import io.github.heartsantor.mytube.ui.components.LoadingBox
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.MediaGrid
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.PillRow
import io.github.heartsantor.mytube.ui.components.RoundIconButton
import io.github.heartsantor.mytube.ui.components.ScreenBar
import io.github.heartsantor.mytube.ui.components.SectionTitle
import io.github.heartsantor.mytube.ui.components.ShortCard
import io.github.heartsantor.mytube.ui.components.ShortWidth
import io.github.heartsantor.mytube.ui.components.StayAtTop
import io.github.heartsantor.mytube.ui.components.SwipeToRemove
import io.github.heartsantor.mytube.ui.components.TonalButton
import io.github.heartsantor.mytube.ui.components.VideoMenu
import io.github.heartsantor.mytube.ui.components.VideoRow
import io.github.heartsantor.mytube.ui.components.fullWidth
import io.github.heartsantor.mytube.ui.components.rememberBarScroll
import io.github.heartsantor.mytube.ui.components.remembersFocus
import io.github.heartsantor.mytube.ui.components.shelfPadding
import io.github.heartsantor.mytube.ui.playlist.OnNewResults
import io.github.heartsantor.mytube.ui.playlist.SearchBar
import io.github.heartsantor.mytube.ui.playlist.SearchField
import io.github.heartsantor.mytube.ui.playlist.Selection
import io.github.heartsantor.mytube.ui.playlist.SelectionActions
import io.github.heartsantor.mytube.ui.playlist.SelectionBar
import io.github.heartsantor.mytube.ui.playlist.SelectionMark
import io.github.heartsantor.mytube.ui.playlist.SelectionMarkSize
import java.time.LocalDate
import kotlinx.coroutines.launch

/** Everything that was watched, day by day. */
@Composable
fun HistoryScreen() {
    val container = LocalContainer.current
    val actions = LocalActions.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val isTv = LocalIsTv.current
    val model = viewModel { HistoryViewModel(container) }
    val state = model.state.collectAsStateWithLifecycle().value
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val incognito by container.settings.incognito.collectAsStateWithLifecycle()
    val selection = model.selection
    val days = state?.days.orEmpty()
    val empty = state?.videos?.isEmpty() == true
    val chosen = state?.videos.orEmpty().filter { it.id in selection }
    var menuOpen by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<Video?>(null) }
    var choosingDate by remember { mutableStateOf(false) }
    // Only on a TV. There a field that is always in the way would open the keyboard whenever the focus passes it.
    var searching by rememberSaveable { mutableStateOf(false) }
    val grid = rememberLazyGridState()
    val barScroll = rememberBarScroll()
    val scope = rememberCoroutineScope()
    if (state != null) {
        OnNewResults(state.query to state.filter) {
            grid.requestScrollToItem(0)
            barScroll.reset()
        }
    }
    // Selecting often starts far down in the list, where the bar that counts is out of sight.
    LaunchedEffect(selection.active) { barScroll.reset() }

    fun remove(removed: List<Video>) = model.remove(removed.map(Video::id)) { undo ->
        messages.show(
            resources.getQuantityString(R.plurals.removed_from_history, removed.size, removed.size),
            resources.getString(R.string.undo), undo,
        )
    }

    if (menuOpen) {
        HistoryMenu(
            model, settings, hasVideos = !empty,
            onSelect = if (isTv || empty) null else { { selection.start() } },
            onChooseDate = if (isTv || days.size <= 7 && state?.isWhole == true) null else { { model.readAll(); choosingDate = true } },
            onDismiss = { menuOpen = false },
        )
    }
    if (choosingDate && days.isNotEmpty()) {
        DateDialog(days.map { it.date }, { choosingDate = false }) { date ->
            scope.launch { grid.scrollToItem(days.itemsBefore(date)) }
        }
    }
    menuFor?.let { video ->
        val entries = buildList {
            add(MenuEntry(resources.getString(R.string.remove_from_history)) { remove(listOf(video)) })
            if (!isTv) add(MenuEntry(resources.getString(R.string.select_videos), Icons.Outlined.Checklist) { selection.start(video.id) })
        }
        VideoMenu(video, entries, own = true) { menuFor = null }
    }

    Column {
        val bar: @Composable () -> Unit = {
            Column {
                when {
                    selection.active -> SelectionBar(chosen.size, state?.shown.orEmpty(), selection)
                    searching -> SearchBar(model.query, { model.query = it }, stringResource(R.string.history_search)) {
                        searching = false
                        model.query = ""
                    }
                    else -> ScreenBar(stringResource(R.string.history)) {
                        if (isTv && !empty) {
                            RoundIconButton(Icons.Filled.Search, stringResource(R.string.history_search), { searching = true })
                        }
                        RoundIconButton(Icons.Filled.MoreVert, stringResource(R.string.more_options), { menuOpen = true })
                    }
                }
                // Not in the list, where it would appear above what is on the screen and go unnoticed.
                if (incognito || !settings.saveHistory) Notice(incognito)
                if (!empty && !isTv) {
                    SearchField(model.query, { model.query = it }, stringResource(R.string.history_search), Modifier.padding(horizontal = 12.dp))
                }
                if (state != null && state.filters.isNotEmpty()) {
                    PillRow(state.filters, state.filter, { stringResource(it.label) }, { model.filter = it })
                }
            }
        }
        CollapsingPage(bar, Modifier.weight(1f), barScroll) { top ->
            if (state == null) return@CollapsingPage
            StayAtTop(days.firstOrNull()?.date, grid) { grid.requestScrollToItem(0) }
            MediaGrid(state = grid, top = top, minColumnWidth = 400.dp, onEndReached = model::readMore) {
                if (empty) {
                    fullWidth("empty") {
                        MessageBox(stringResource(R.string.history_empty), stringResource(R.string.find_video)) { actions.open(SearchRoute()) }
                    }
                } else if (days.isEmpty()) {
                    fullWidth("nothing") { if (state.isWhole) MessageBox(stringResource(R.string.no_results)) else LoadingBox() }
                }
                days.forEach { day ->
                    fullWidth(day.date.toString()) { SectionTitle(dayLabel(day.date, state.dates)) }
                    // A video can be there on several days.
                    items(day.videos, key = { "${day.date}${it.video.id}" }, contentType = { "video" }) { watched ->
                        val video = watched.video
                        val selected = video.id in selection
                        SwipeToRemove({ remove(listOf(video)) }, Modifier.animateItem(), enabled = !selection.active) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (selection.active) SelectionMark(selected, { selection.toggle(video.id) }, SelectionMarkSize)
                                VideoRow(
                                    video,
                                    watched.progress,
                                    onClick = { if (selection.active) selection.toggle(video.id) else actions.play(video, listOf(video)) },
                                    onMenu = if (selection.active) null else { { menuFor = video } },
                                    Modifier.weight(1f).remembersFocus("${day.date}${video.id}")
                                        .semantics { if (selection.active) this.selected = selected },
                                    highlighted = selected,
                                    pictureWidth = if (selection.active) 120.dp else 160.dp,
                                )
                            }
                        }
                    }
                    if (day.shorts.isNotEmpty()) {
                        fullWidth("shorts${day.date}", bleed = true) { ShortsRow(day, selection) { menuFor = it } }
                    }
                }
            }
        }
        if (selection.active) {
            SelectionActions(chosen, onRemove = { remove(chosen) }, onDone = selection::end)
        }
    }
}

/** Explains why nothing new appears here, with the way to change it. */
@Composable
private fun Notice(incognito: Boolean) {
    val container = LocalContainer.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 8.dp).background(MaterialTheme.colorScheme.surfaceContainer, CardShape)
            .padding(start = 16.dp, top = 8.dp, end = 12.dp, bottom = 8.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        Text(
            stringResource(if (incognito) R.string.history_incognito else R.string.history_paused),
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
        )
        if (incognito) TonalButton(stringResource(R.string.turn_off), { container.settings.incognito.value = false })
        else TonalButton(stringResource(R.string.turn_on), { container.launch { this.settings.update { it.copy(saveHistory = true) } } })
    }
}

@Composable
private fun ShortsRow(day: HistoryDay, selection: Selection, onMenu: (Video) -> Unit) {
    val actions = LocalActions.current
    val colors = MaterialTheme.colorScheme
    val side = shelfPadding()
    Column(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.nav_shorts), Modifier.padding(horizontal = side), style = MaterialTheme.typography.titleSmall)
        LazyRow(Modifier.focusGroup(), contentPadding = PaddingValues(horizontal = side), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(day.shorts, key = { it.video.id }) { (video) ->
                val selected = video.id in selection
                Box {
                    ShortCard(
                        video,
                        onClick = { if (selection.active) selection.toggle(video.id) else actions.play(video, listOf(video)) },
                        onMenu = { if (selection.active) selection.toggle(video.id) else onMenu(video) },
                        Modifier.width(ShortWidth).remembersFocus("${day.date}${video.id}").semantics { if (selection.active) this.selected = selected },
                    )
                    if (selection.active) {
                        // Visible on any picture.
                        val circle = Modifier.padding(4.dp).size(40.dp).background(colors.background.copy(alpha = 0.8f), CircleShape)
                        SelectionMark(selected, { selection.toggle(video.id) }, circle)
                    }
                }
            }
        }
    }
}

@Composable
private fun dayLabel(day: LocalDate, dates: Map<LocalDate, String>): String {
    val today = rememberToday()
    return when (day) {
        today -> stringResource(R.string.today)
        today.minusDays(1) -> stringResource(R.string.yesterday)
        else -> dates[day].orEmpty()
    }
}
