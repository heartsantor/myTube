package io.github.heartsantor.mytube.ui.playlist

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.LibraryRepository
import io.github.heartsantor.mytube.data.local.PlaylistEntity
import io.github.heartsantor.mytube.data.local.PlaylistSummary
import io.github.heartsantor.mytube.data.remote.MixPage
import io.github.heartsantor.mytube.model.RemotePlaylist
import io.github.heartsantor.mytube.ui.LocalPlaylistRoute
import io.github.heartsantor.mytube.ui.PlaylistRoute
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.text.Collator

enum class PlaylistFilter(@StringRes val label: Int) {
    ALL(R.string.filter_all), OWN(R.string.playlists_own), SAVED(R.string.playlists_saved), MIXES(R.string.playlists_mixes)
}

/** A list of the user's own or one saved from YouTube. */
@Immutable
data class PlaylistEntry(
    val title: String,
    val thumbnail: String?,
    /** -1 when unknown. */
    val count: Long,
    /** Empty for the user's own lists. */
    val owner: String,
    val kind: PlaylistFilter,
    val route: Any,
) {
    val key get() = route.toString()
}

/** "Favorites" is made by the app, so its name is translated. */
@Composable
fun PlaylistEntry.name(): String =
    if (route == LocalPlaylistRoute(PlaylistEntity.FAVORITES_ID)) stringResource(R.string.favorites) else title

/** All lists but "Watch later", which has a place of its own: first the ones in use, then those saved from YouTube. */
fun LibraryRepository.playlistEntries(): Flow<List<PlaylistEntry>> = combine(playlists, savedPlaylists, ::playlistEntries)

fun playlistEntries(own: List<PlaylistSummary>, saved: List<RemotePlaylist>): List<PlaylistEntry> =
    own.filter {
        // An old list of the app that only matters to those who have used it.
        it.id != PlaylistEntity.WATCH_LATER_ID && (it.id != PlaylistEntity.FAVORITES_ID || it.videoCount > 0)
    }.sortedByDescending { maxOf(it.usedAt, it.createdAt) }.map {
        PlaylistEntry(it.name, it.thumbnail, it.videoCount.toLong(), "", PlaylistFilter.OWN, LocalPlaylistRoute(it.id))
    } + saved.map {
        val kind = if (MixPage.isMix(it.id)) PlaylistFilter.MIXES else PlaylistFilter.SAVED
        PlaylistEntry(it.title, it.thumbnail, if (kind == PlaylistFilter.MIXES) -1 else it.videoCount, it.channelName, kind, PlaylistRoute(it.id))
    }

fun List<PlaylistEntry>.byTitle(): List<PlaylistEntry> = sortedWith(compareBy(Collator.getInstance()) { it.title })
