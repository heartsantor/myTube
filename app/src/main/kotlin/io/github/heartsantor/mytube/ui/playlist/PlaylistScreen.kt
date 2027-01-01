package io.github.heartsantor.mytube.ui.playlist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.model.RemotePlaylist
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.YouTubeIds
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.LocalPlaylistRoute
import io.github.heartsantor.mytube.ui.components.AppSheet
import io.github.heartsantor.mytube.ui.components.ChoiceRow
import io.github.heartsantor.mytube.ui.components.LoadFailed
import io.github.heartsantor.mytube.ui.components.LoadingBox
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.ScreenBar
import io.github.heartsantor.mytube.ui.components.VideoRow
import io.github.heartsantor.mytube.ui.components.remembersFocus
import io.github.heartsantor.mytube.ui.components.shareLink
import io.github.heartsantor.mytube.ui.visible

/** A playlist on YouTube. */
@Composable
fun PlaylistScreen(id: String) {
    val container = LocalContainer.current
    val actions = LocalActions.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val context = LocalContext.current
    val model = viewModel(key = id) { PlaylistViewModel(container, id) }
    val playlist = model.playlist.collectAsStateWithLifecycle().value
    val state by model.videos.state.collectAsStateWithLifecycle()
    val loaded by model.loaded.collectAsStateWithLifecycle()
    val progress by container.library.progress.collectAsStateWithLifecycle()
    val saved by remember(id) { container.library.isPlaylistSaved(id) }.collectAsStateWithLifecycle(false)
    val playing = playingVideoId()
    val videos = state.items.visible()
    val error = state.error

    if (playlist == null) {
        return Column {
            ScreenBar("")
            if (error == null) LoadingBox() else LoadFailed(error, model.videos::refresh, onLeave = actions.back)
        }
    }

    var menuOpen by remember { mutableStateOf(false) }

    fun setSaved(save: Boolean) = container.launch { library.setPlaylistSaved(playlist, save) }

    fun copy() = model.copy(
        onDone = { newId, count ->
            messages.show(resources.getQuantityString(R.plurals.videos_copied, count, count), resources.getString(R.string.open)) {
                actions.open(LocalPlaylistRoute(newId))
            }
        },
        onFailed = { messages.show(resources.getString(R.string.copy_failed)) },
    )

    if (menuOpen) {
        AppSheet({ menuOpen = false }, playlist.title) {
            ChoiceRow(
                stringResource(R.string.copy_playlist),
                { menuOpen = false; copy() },
                icon = Icons.AutoMirrored.Filled.PlaylistAdd,
            )
        }
    }
    PlaylistPage(
        title = playlist.title,
        cover = playlist.thumbnail,
        list = rememberLazyListState(),
        header = { wide ->
            PlaylistHeader(
                playlist.title, playlist.thumbnail, wide,
                owner = playlist.channelName,
                details = remoteDetails(playlist, model.isMix, if (state.hasMore) null else videos),
                onPlay = if (videos.isEmpty()) null else { { model.play(videos.first(), videos, actions.play) } },
                onShuffle = { model.shuffle(videos, actions.play) },
            ) {
                RoundButton(
                    if (saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                    stringResource(if (saved) R.string.remove_from_you else R.string.save_to_you),
                    {
                        setSaved(!saved)
                        messages.show(
                            resources.getString(if (saved) R.string.removed_from_you else R.string.saved_to_you),
                            resources.getString(R.string.undo),
                        ) { setSaved(saved) }
                    },
                )
                if (!LocalIsTv.current) RoundButton(Icons.Outlined.Share, stringResource(R.string.share), { shareLink(context, playlist.title, YouTubeIds.playlistUrl(id)) })
                RoundButton(Icons.Filled.MoreVert, stringResource(R.string.more_options), { menuOpen = true })
            }
            loaded?.let { LoadingAll(it.count, it.total) }
        },
        onEndReached = { if (state.error == null) model.videos.loadMore() },
    ) {
        items(videos, key = Video::key, contentType = { "video" }) { video ->
            VideoRow(
                video,
                progress[video.id],
                onClick = { model.play(video, videos, actions.play) },
                onMenu = { actions.showMenu(video, null) },
                Modifier.remembersFocus(video.key),
                highlighted = video.id == playing,
            )
        }
        when {
            state.loading -> item("loading") { LoadingBox() }
            error != null -> item("error") { LoadFailed(error, model.videos::loadMore) }
            videos.isEmpty() && !state.hasMore -> item("empty") { MessageBox(stringResource(R.string.nothing_here)) }
        }
    }
}

/** @param all the videos, or null as long as some are not loaded, because then the total length is not known */
@Composable
private fun remoteDetails(playlist: RemotePlaylist, isMix: Boolean, all: List<Video>?): String {
    val count = playlist.videoCount.toInt()
    return when {
        isMix -> stringResource(R.string.mix_about)
        all != null -> playlistDetails(maxOf(count, all.size), all.sumOf { it.durationSec })
        count > 0 -> pluralStringResource(R.plurals.video_count, count, count)
        else -> ""
    }
}

@Composable
private fun LoadingAll(loaded: Int, total: Long) {
    Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp), Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(R.string.loading_whole_list, loaded),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (total > 0) LinearProgressIndicator({ (loaded.toFloat() / total).coerceAtMost(1f) }, Modifier.fillMaxWidth())
        else LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}
