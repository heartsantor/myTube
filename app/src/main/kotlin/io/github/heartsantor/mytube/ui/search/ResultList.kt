package io.github.heartsantor.mytube.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.settings.ShortsPlace
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.VideoProgress
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.components.Avatar
import io.github.heartsantor.mytube.ui.components.CardShape
import io.github.heartsantor.mytube.ui.components.ChannelName
import io.github.heartsantor.mytube.ui.components.FilterPill
import io.github.heartsantor.mytube.ui.components.LocalEdgeToEdge
import io.github.heartsantor.mytube.ui.components.MediaGrid
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.MetaLine
import io.github.heartsantor.mytube.ui.components.PillRow
import io.github.heartsantor.mytube.ui.components.Shelf
import io.github.heartsantor.mytube.ui.components.ShortsShelf
import io.github.heartsantor.mytube.ui.components.SubscribeButton
import io.github.heartsantor.mytube.ui.components.cardClickable
import io.github.heartsantor.mytube.ui.components.filteredEnd
import io.github.heartsantor.mytube.ui.components.fullWidth
import io.github.heartsantor.mytube.ui.components.listEnd
import io.github.heartsantor.mytube.ui.components.mediaItems
import io.github.heartsantor.mytube.ui.components.rememberFiller
import io.github.heartsantor.mytube.ui.components.remembersFocus
import io.github.heartsantor.mytube.ui.components.shelfPadding
import io.github.heartsantor.mytube.ui.components.shortsColumns
import io.github.heartsantor.mytube.ui.components.shortsLines
import io.github.heartsantor.mytube.ui.counted

/** @param filterFocus where a remote goes on after a search */
@Composable
fun ResultPage(
    request: SearchRequest,
    results: SearchResults,
    grid: LazyGridState,
    filterFocus: FocusRequester,
    onSelect: (SearchKind) -> Unit,
    onFilter: (SearchFilters) -> Unit,
    onSearch: (String) -> Unit,
    onExact: () -> Unit,
) {
    Column {
        KindRow(request, filterFocus, onSelect, onFilter)
        // Each set of results starts anew, but the pills above have to keep the focus.
        key(request) { ResultList(request, results, grid, onFilter, onSearch, onExact) }
    }
}

@Composable
private fun ResultList(
    request: SearchRequest,
    results: SearchResults,
    grid: LazyGridState,
    onFilter: (SearchFilters) -> Unit,
    onSearch: (String) -> Unit,
    onExact: () -> Unit,
) {
    val container = LocalContainer.current
    val state by results.rows.state.collectAsStateWithLifecycle()
    val spelling by results.spelling.collectAsStateWithLifecycle()
    val progress by container.library.progress.collectAsStateWithLifecycle()
    val filter by container.filter.collectAsStateWithLifecycle()
    val unwatched = request.kind == SearchKind.UNWATCHED
    val rows = remember(state.items, filter, if (unwatched) progress else null) {
        state.items.allowedBy(filter).let { if (unwatched) it.unwatched(progress) else it }
    }
    val filler = if (unwatched) rememberFiller(request, results.rows, state, rows.size) else null
    val columns = shortsColumns()
    val noResults = stringResource(R.string.no_results)
    val nothingWatched = stringResource(R.string.search_nothing_watched)

    fun loadMore() {
        if (filler != null) filler.endReached(rows.size) else if (state.error == null && rows.isNotEmpty()) results.rows.loadMore()
    }
    MediaGrid(state = grid, onEndReached = ::loadMore) {
        spelling(request, spelling, onSearch, onExact)
        if (request.kind == SearchKind.SHORTS) {
            shortsLines(rows.mapNotNull { (it as? SearchRow.Item)?.item as? Video }, columns)
        } else {
            rows.forEach { row ->
                when (row) {
                    is SearchRow.Item -> mediaItems(listOf(row.item), progress)
                    is SearchRow.TopChannel -> fullWidth(row.key, bleed = true) { TopChannel(row.channel, row.videos, progress) }
                    is SearchRow.Shorts -> fullWidth(row.key, bleed = true) { ShortsShelf(row.videos) }
                }
            }
        }
        if (filler != null && state.items.isNotEmpty()) {
            filteredEnd(filler, state, rows.size, results.rows::loadMore, noResults)
        } else if (request.kind == SearchKind.WATCHED) {
            listEnd(state, rows.isEmpty(), results.rows::loadMore, nothingWatched)
        } else if (rows.isEmpty() && !state.loading && !state.hasMore && state.error == null && request.filterCount > 0) {
            fullWidth("empty") {
                MessageBox(stringResource(R.string.search_nothing_with_filters), stringResource(R.string.search_reset_filters)) {
                    onFilter(SearchFilters())
                }
            }
        } else {
            listEnd(
                state, rows.isEmpty(), results.rows::loadMore, noResults,
                skeletons = request.findsVideos && request.kind != SearchKind.SHORTS,
            )
        }
    }
}

@Composable
private fun KindRow(
    request: SearchRequest,
    filterFocus: FocusRequester,
    onSelect: (SearchKind) -> Unit,
    onFilter: (SearchFilters) -> Unit,
) {
    val settings by LocalContainer.current.settings.settings.collectAsStateWithLifecycle()
    val hidesShorts = ShortsPlace.SEARCH in settings.hideShortsIn
    val kinds = remember(hidesShorts) { SearchKind.entries.filter { it != SearchKind.SHORTS || !hidesShorts } }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    PillRow(kinds, request.kind, { it.label() }, onSelect, leading = {
        val count = request.filterCount
        FilterPill(
            if (count == 0) stringResource(R.string.search_filters) else stringResource(R.string.search_filters_active, count),
            selected = count > 0,
            onClick = { showFilters = true },
            Modifier.focusRequester(filterFocus),
            icon = Icons.Filled.Tune,
            role = Role.Button,
        )
    })
    if (showFilters) FilterSheet(request, onFilter) { showFilters = false }
}

@Composable
private fun SearchKind.label() = stringResource(
    when (this) {
        SearchKind.ALL -> R.string.filter_all
        SearchKind.VIDEOS -> R.string.filter_videos
        SearchKind.SHORTS -> R.string.nav_shorts
        SearchKind.CHANNELS -> R.string.filter_channels
        SearchKind.PLAYLISTS -> R.string.playlists
        SearchKind.LIVE -> R.string.tab_live
        SearchKind.RECENT -> R.string.home_recent
        SearchKind.UNWATCHED -> R.string.filter_unwatched
        SearchKind.WATCHED -> R.string.filter_watched
    },
)

private fun LazyGridScope.spelling(request: SearchRequest, spelling: Spelling, onSearch: (String) -> Unit, onExact: () -> Unit) {
    if (spelling.corrected != null) {
        fullWidth("corrected", bleed = true) {
            Column(Modifier.padding(bottom = 8.dp)) {
                SpellingLine(R.string.search_showing_results_for, spelling.corrected) { onSearch(spelling.corrected) }
                SpellingLine(R.string.search_instead_for, request.query, onExact)
            }
        }
    } else if (spelling.suggestion != null) {
        fullWidth("suggestion", bleed = true) {
            SpellingLine(R.string.search_did_you_mean, spelling.suggestion) { onSearch(spelling.suggestion) }
        }
    }
}

@Composable
private fun SpellingLine(text: Int, words: String, onClick: () -> Unit) {
    val line = stringResource(text, words)
    val start = line.lastIndexOf(words)
    Row(
        Modifier.fillMaxWidth().cardClickable(RoundedCornerShape(8.dp), onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            AnnotatedString(line, listOf(AnnotatedString.Range(SpanStyle(fontWeight = FontWeight.Bold), start, start + words.length))),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** The channel that was searched for, large enough not to be missed between the videos, and what it has made last. */
@Composable
private fun TopChannel(channel: Channel, videos: List<Video>, progress: Map<String, VideoProgress>) {
    val actions = LocalActions.current
    val isNarrow = LocalEdgeToEdge.current
    val side = Modifier.padding(horizontal = shelfPadding())
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(side.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            // The button is beside this part, not in it. A remote could not reach it there.
            Row(
                Modifier.weight(1f).remembersFocus(channel.key).cardClickable(CardShape) { actions.openChannel(channel.id) }
                    .padding(vertical = 8.dp, horizontal = if (isNarrow) 0.dp else 12.dp),
                Arrangement.spacedBy(16.dp),
                Alignment.CenterVertically,
            ) {
                Avatar(channel.avatar, 88.dp, name = channel.name)
                Column(Modifier.weight(1f)) {
                    ChannelName(channel.name, channel.verified, style = MaterialTheme.typography.titleMedium)
                    if (channel.subscribers >= 0) MetaLine(counted(R.plurals.subscribers, channel.subscribers))
                }
            }
            if (!isNarrow) SubscribeButton(channel)
        }
        if (isNarrow) SubscribeButton(channel, side.fillMaxWidth())
        if (videos.isNotEmpty()) Shelf(videos, progress, channel.key, Modifier.padding(top = 12.dp))
    }
}
