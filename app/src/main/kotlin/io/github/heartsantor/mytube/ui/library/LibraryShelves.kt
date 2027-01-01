package io.github.heartsantor.mytube.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.WatchedVideo
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.ui.HistoryRoute
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.MenuEntry
import io.github.heartsantor.mytube.ui.PlaylistsRoute
import io.github.heartsantor.mytube.ui.components.CardShape
import io.github.heartsantor.mytube.ui.components.LocalEdgeToEdge
import io.github.heartsantor.mytube.ui.components.MetaLine
import io.github.heartsantor.mytube.ui.components.PlaylistPicture
import io.github.heartsantor.mytube.ui.components.RoundIconButton
import io.github.heartsantor.mytube.ui.components.SectionTitle
import io.github.heartsantor.mytube.ui.components.StayAtTop
import io.github.heartsantor.mytube.ui.components.TonalButton
import io.github.heartsantor.mytube.ui.components.VideoCard
import io.github.heartsantor.mytube.ui.components.VideoMenu
import io.github.heartsantor.mytube.ui.components.cardClickable
import io.github.heartsantor.mytube.ui.components.remembersFocus
import io.github.heartsantor.mytube.ui.components.shelfPadding
import io.github.heartsantor.mytube.ui.components.textInset
import io.github.heartsantor.mytube.ui.playlist.PlaylistEntry
import io.github.heartsantor.mytube.ui.playlist.name

private val CardWidth = 160.dp

/** The last videos, to go on with one or to find it again. */
@Composable
fun HistoryShelf(history: List<WatchedVideo>, onRemove: (String) -> Unit) {
    val actions = LocalActions.current
    var menuFor by remember { mutableStateOf<Video?>(null) }
    menuFor?.let { video ->
        val removal = MenuEntry(stringResource(R.string.remove_from_history)) { onRemove(video.id) }
        VideoMenu(video, listOf(removal), own = true) { menuFor = null }
    }
    Shelf(stringResource(R.string.history), { actions.open(HistoryRoute) }, first = history.first().video.id) {
        items(history, key = { it.video.key }) { watched ->
            val video = watched.video
            VideoCard(
                video,
                watched.progress,
                onClick = { actions.play(video, listOf(video)) },
                onMenu = { menuFor = video },
                Modifier.animateItem().width(CardWidth).remembersFocus("history:${video.id}"),
                showAvatar = false,
            )
        }
    }
}

@Composable
fun PlaylistShelf(playlists: List<PlaylistEntry>, onCreate: () -> Unit) {
    val actions = LocalActions.current
    Shelf(
        stringResource(R.string.playlists),
        { actions.open(PlaylistsRoute) },
        first = playlists.first().key,
        buttons = { RoundIconButton(Icons.Filled.Add, stringResource(R.string.new_playlist), onCreate) },
    ) {
        items(playlists, key = { it.key }) { playlist ->
            PlaylistStack(playlist, { actions.open(playlist.route) }, Modifier.animateItem().width(CardWidth).remembersFocus(playlist.key))
        }
    }
}

/** @param first key of the first card */
@Composable
private fun Shelf(
    title: String,
    onViewAll: () -> Unit,
    first: String,
    buttons: @Composable RowScope.() -> Unit = {},
    cards: LazyListScope.() -> Unit,
) {
    val side = shelfPadding()
    val list = rememberLazyListState()
    StayAtTop(first, list) { list.requestScrollToItem(0) }
    Column(Modifier.padding(bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = side, end = side), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            SectionTitle(title, Modifier.weight(1f))
            buttons()
            TonalButton(stringResource(R.string.view_all), onViewAll, Modifier.remembersFocus("all:$title"))
        }
        // The cards are small ones with round corners, also on a phone.
        CompositionLocalProvider(LocalEdgeToEdge provides false) {
            LazyRow(
                Modifier.focusGroup(),
                list,
                contentPadding = PaddingValues(horizontal = side),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                content = cards,
            )
        }
    }
}

/** A cover with the edges of more pictures behind it. */
@Composable
private fun PlaylistStack(playlist: PlaylistEntry, onClick: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.cardClickable(CardShape, onClick = onClick)) {
        Edge(16, colors.surfaceVariant)
        Edge(8, colors.surfaceContainerHighest)
        PlaylistPicture(playlist.thumbnail, playlist.count, Modifier.fillMaxWidth(), CardShape)
        Column(Modifier.padding(horizontal = textInset(), vertical = 8.dp)) {
            Text(
                playlist.name(),
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            MetaLine(playlist.owner)
        }
    }
}

@Composable
private fun Edge(inset: Int, color: Color) {
    Box(
        Modifier.padding(start = inset.dp, end = inset.dp, bottom = 1.5.dp).fillMaxWidth().height(3.dp)
            .background(color, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)),
    )
}
