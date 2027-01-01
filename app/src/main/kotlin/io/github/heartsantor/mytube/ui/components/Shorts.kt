package io.github.heartsantor.mytube.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.ui.LocalActions

/** In a row that moves sideways. */
val ShortWidth = 150.dp

/**
 * Shorts side by side in one line between other videos. Playing one goes on with the ones after it.
 *
 * @param videos null while they are loading
 */
@Composable
fun ShortsShelf(
    videos: List<Video>?,
    title: @Composable () -> Unit = { SectionTitle(stringResource(R.string.nav_shorts), Modifier.padding(horizontal = shelfPadding())) },
) {
    Column(Modifier.padding(bottom = 16.dp)) {
        title()
        LazyRow(contentPadding = PaddingValues(horizontal = shelfPadding()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (videos == null) {
                items(4) { Box(Modifier.width(ShortWidth).aspectRatio(9f / 16f).clip(CardShape).background(MaterialTheme.colorScheme.surfaceVariant)) }
            } else {
                items(videos, key = Video::key) { ShortInList(it, videos, Modifier.width(ShortWidth)) }
            }
        }
    }
}

/** How many Shorts fit next to each other in a list that has nothing else. */
@Composable
fun shortsColumns(): Int = (LocalConfiguration.current.screenWidthDp / 170).coerceAtLeast(2)

/** Shorts are narrower than the columns of a grid for videos, so each line of it holds several. */
fun LazyGridScope.shortsLines(videos: List<Video>, columns: Int) {
    videos.chunked(columns).forEach { line ->
        item(key = "line:" + line.first().id, span = { GridItemSpan(maxLineSpan) }, contentType = "shorts") {
            val side = if (LocalEdgeToEdge.current) 8.dp else 0.dp
            Row(Modifier.padding(horizontal = side, vertical = 4.dp), Arrangement.spacedBy(8.dp)) {
                line.forEach { ShortInList(it, videos, Modifier.weight(1f)) }
                repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ShortInList(video: Video, all: List<Video>, modifier: Modifier) {
    val actions = LocalActions.current
    ShortCard(video, { actions.play(video, all) }, { actions.showMenu(video, null) }, modifier.remembersFocus(video.key))
}
