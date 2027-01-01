package io.github.heartsantor.mytube.ui.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.MenuEntry
import io.github.heartsantor.mytube.ui.SearchRoute
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.RoundIconButton
import io.github.heartsantor.mytube.ui.components.ScreenBar
import io.github.heartsantor.mytube.ui.components.SwipeToRemove
import io.github.heartsantor.mytube.ui.components.VideoMenu
import io.github.heartsantor.mytube.ui.components.VideoRow
import io.github.heartsantor.mytube.ui.components.remembersFocus
import io.github.heartsantor.mytube.ui.playlist.ENOUGH_TO_SEARCH
import io.github.heartsantor.mytube.ui.playlist.OnNewResults
import io.github.heartsantor.mytube.ui.playlist.PlaylistHeader
import io.github.heartsantor.mytube.ui.playlist.PlaylistPage
import io.github.heartsantor.mytube.ui.playlist.SearchBar
import io.github.heartsantor.mytube.ui.playlist.matches
import io.github.heartsantor.mytube.ui.playlist.playingVideoId
import io.github.heartsantor.mytube.ui.playlist.playlistDetails
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

class LikedViewModel(private val container: AppContainer) : ViewModel() {
    /** Newest like first; null while loading. */
    val videos = container.reactions.liked.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Null while the list is not being searched. */
    var query by mutableStateOf<String?>(null)

    /** @param onDone gets a way to undo it */
    fun unlike(video: Video, onDone: (undo: () -> Unit) -> Unit) = container.launch {
        val rating = reactions.removeRating(video.id) ?: return@launch
        onDone { container.launch { reactions.restoreRating(rating) } }
    }
}

@Composable
fun LikedScreen() {
    val container = LocalContainer.current
    val actions = LocalActions.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val model = viewModel { LikedViewModel(container) }
    val videos = model.videos.collectAsStateWithLifecycle().value ?: return
    val progress by container.library.progress.collectAsStateWithLifecycle()
    val playing = playingVideoId()
    val title = stringResource(R.string.liked_videos)
    val query = model.query
    val shown = remember(videos, query) { videos.filter { it.matches(query.orEmpty().trim()) } }
    val cover = videos.firstOrNull()?.thumbnail
    val list = rememberLazyListState()
    OnNewResults(query) { list.requestScrollToItem(0) }
    var menuFor by remember { mutableStateOf<Video?>(null) }

    if (videos.isEmpty()) {
        return Column {
            ScreenBar(title)
            MessageBox(stringResource(R.string.liked_empty), stringResource(R.string.find_video)) { actions.open(SearchRoute()) }
        }
    }

    fun unlike(video: Video) = model.unlike(video) { undo ->
        messages.show(resources.getString(R.string.like_removed), resources.getString(R.string.undo), undo)
    }
    menuFor?.let { video ->
        val removal = MenuEntry(stringResource(R.string.remove_like), Icons.Outlined.ThumbUp) { unlike(video) }
        VideoMenu(video, listOf(removal), own = true) { menuFor = null }
    }

    PlaylistPage(
        title = title,
        cover = cover,
        list = list,
        header = { wide ->
            PlaylistHeader(
                title, cover, wide,
                details = playlistDetails(videos.size, videos.sumOf { it.durationSec }),
                onPlay = { actions.play(videos.first(), videos) },
                onShuffle = { videos.shuffled().let { actions.play(it.first(), it) } },
            )
        },
        actions = {
            if (videos.size >= ENOUGH_TO_SEARCH) {
                RoundIconButton(Icons.Filled.Search, stringResource(R.string.search_playlist), { model.query = "" })
            }
        },
        modeBar = query?.let { text ->
            { SearchBar(text, { model.query = it }, stringResource(R.string.search_playlist), { model.query = null }) }
        },
        showHeader = query == null,
    ) {
        items(shown, key = Video::key, contentType = { "video" }) { video ->
            SwipeToRemove({ unlike(video) }, Modifier.animateItem()) {
                VideoRow(
                    video,
                    progress[video.id],
                    onClick = { actions.play(video, shown) },
                    onMenu = { menuFor = video },
                    Modifier.remembersFocus(video.key),
                    highlighted = video.id == playing,
                )
            }
        }
        if (shown.isEmpty()) item("nothing") { MessageBox(stringResource(R.string.no_results)) }
    }
}
