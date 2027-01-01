package io.github.heartsantor.mytube.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.MediaItemRef
import io.github.heartsantor.mytube.model.RemotePlaylist
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.VideoProgress
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.MenuEntry

private val CardWidth = 200.dp

/**
 * Cards side by side in one line.
 *
 * @param place tells this row from others on the same page that may have the same videos
 * @param queue what goes on playing after the chosen video
 */
@Composable
fun Shelf(
    items: List<MediaItemRef>,
    progress: Map<String, VideoProgress>,
    place: String,
    modifier: Modifier = Modifier,
    queue: (Video) -> List<Video> = ::listOf,
    menuEntry: (Video) -> MenuEntry? = { null },
) {
    val actions = LocalActions.current
    val padding = shelfPadding()
    // The cards are narrower than the screen, so they keep their rounded corners.
    CompositionLocalProvider(LocalEdgeToEdge provides false) {
        LazyRow(
            modifier.returnsToSameCard(),
            contentPadding = PaddingValues(horizontal = padding),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(items, key = MediaItemRef::key, contentType = { it::class }) { item ->
                val card = Modifier.width(CardWidth).remembersFocus("$place:${item.key}")
                when (item) {
                    is Video -> VideoCard(
                        item,
                        progress[item.id],
                        onClick = { actions.play(item, queue(item)) },
                        onMenu = { actions.showMenu(item, menuEntry(item)) },
                        card,
                        showAvatar = false,
                    )
                    is Channel -> ChannelCard(item, { actions.openChannel(item.id) }, card)
                    is RemotePlaylist -> PlaylistCard(item, { actions.openPlaylist(item.id) }, card)
                }
            }
        }
    }
}

/** The name of a row that moves sideways. Tapping it shows everything the row is a part of. */
@Composable
fun ShelfTitle(text: String, onOpen: (() -> Unit)?, onMenu: (() -> Unit)? = null) {
    val padding = shelfPadding()
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    val interaction = remember { MutableInteractionSource() }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).then(
                if (onOpen == null) Modifier
                else Modifier.focusFrame(interaction, RoundedCornerShape(8.dp))
                    .clickable(interaction, ripple(), onClickLabel = stringResource(R.string.view_all), onClick = onOpen),
            ).padding(start = padding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionTitle(text, Modifier.weight(1f, fill = false))
            if (onOpen != null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.padding(start = 2.dp, top = 8.dp), tint)
        }
        if (onMenu != null) RoundIconButton(Icons.Filled.MoreVert, stringResource(R.string.more_options), onMenu, tint = tint)
    }
}
