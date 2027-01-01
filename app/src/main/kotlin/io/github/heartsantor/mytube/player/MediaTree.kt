package io.github.heartsantor.mytube.player

import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.local.PlaylistEntity
import io.github.heartsantor.mytube.data.remote.SearchFilter
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.ui.components.nameOf
import io.github.heartsantor.mytube.ui.playlist.sortedFor
import kotlinx.coroutines.flow.first

/** Names an entry of the tree: a list, or one video in it. */
internal data class TreeId(val list: String, val index: Int? = null) {
    override fun toString() = if (index == null) list else "$index$SEPARATOR$list"

    companion object {
        private const val SEPARATOR = '|'

        /** What was searched for can contain anything, so the number comes first. */
        fun of(text: String): TreeId {
            val index = text.substringBefore(SEPARATOR, "").toIntOrNull() ?: return TreeId(text)
            return TreeId(text.substringAfter(SEPARATOR), index)
        }
    }
}

/** The lists of the user as a car shows them: few, short and two levels deep. */
internal class MediaTree(private val context: Context, private val container: AppContainer) {
    /** Kept, so that the number of an entry still means the same video when it is chosen. */
    private val opened = HashMap<String, List<Video>>()

    val root = folder(ROOT, context.getString(R.string.app_name))

    suspend fun item(id: String): MediaItem? {
        val (list, index) = TreeId.of(id)
        if (index != null) return opened[list]?.getOrNull(index)?.let { entry(it, list, index) }
        return if (list == ROOT) root else (children(ROOT) + children(PLAYLISTS)).find { it.mediaId == list }
    }

    suspend fun children(list: String): List<MediaItem> = when (list) {
        // Cars show four at most.
        ROOT -> listOf(
            folder(CONTINUE, R.string.continue_watching), folder(PLAYLIST + PlaylistEntity.WATCH_LATER_ID, R.string.watch_later),
            folder(PLAYLISTS, R.string.playlists), folder(QUEUE, R.string.queue),
        )
        PLAYLISTS -> listOf(folder(LIKED, R.string.liked_videos)) + container.library.playlists.first()
            .filter { it.id != PlaylistEntity.WATCH_LATER_ID && it.videoCount > 0 }
            .map { folder(PLAYLIST + it.id, context.resources.nameOf(it)) }
        else -> entries(list, load(list))
    }

    /** @param again false for the results of the last time */
    suspend fun search(words: String, again: Boolean): List<MediaItem> {
        val list = SEARCH + words
        return entries(list, opened[list]?.takeUnless { again } ?: load(list))
    }

    /** @return false when there is nothing to play */
    suspend fun play(item: MediaItem): Boolean {
        val words = item.requestMetadata.searchQuery
        if (words != null && words.isBlank()) return goOn()
        val (list, index) = if (words != null) TreeId(SEARCH + words, 0) else TreeId.of(item.mediaId)
        if (list == QUEUE && index != null) {
            container.playback.playFromQueue(index)
            return true
        }
        val videos = opened[list] ?: load(list)
        container.playback.play(videos.getOrNull(index ?: 0) ?: return false, videos)
        return true
    }

    /** For somebody who just wants to hear something. */
    private suspend fun goOn(): Boolean {
        container.playback.restoreLastSession()
        if (container.playback.state.value.video != null) container.playback.resume()
        else load(CONTINUE).let { container.playback.play(it.firstOrNull() ?: return false, it) }
        return true
    }

    private suspend fun load(list: String): List<Video> {
        val library = container.library
        val videos = when {
            list == CONTINUE -> library.unfinished().first().map { it.video }
            list == LIKED -> container.reactions.liked.first()
            list == QUEUE -> container.playback.state.value.queue
            list.startsWith(PLAYLIST) -> list.removePrefix(PLAYLIST).toLongOrNull()?.let { playlist(it) }.orEmpty()
            list.startsWith(SEARCH) -> container.youTube.search(list.removePrefix(SEARCH), SearchFilter.VIDEOS).items
                .filterIsInstance<Video>().filter { !it.isUpcoming && container.filter.value.allows(it) }
            else -> emptyList()
        }
        return videos.take(MAX_ENTRIES).also { opened[list] = it }
    }

    private suspend fun playlist(id: Long): List<Video> {
        val sort = container.library.playlists.first().find { it.id == id }?.sort ?: return emptyList()
        return container.library.playlistVideos(id).first().sortedFor(sort, container.library.playlistItems(id).first().associate { it.videoId to it.addedAt })
    }

    private fun entries(list: String, videos: List<Video>) = videos.mapIndexed { index, video -> entry(video, list, index) }

    private fun folder(id: String, @StringRes title: Int) = folder(id, context.getString(title))

    private fun folder(id: String, title: String) = item(id, MediaMetadata.Builder().setTitle(title).setIsBrowsable(true).setIsPlayable(false))

    private fun entry(video: Video, list: String, index: Int) = item(
        TreeId(list, index).toString(),
        MediaMetadata.Builder().setTitle(video.title).setArtist(video.channelName).setArtworkUri(video.thumbnail?.let(Uri::parse))
            .setIsBrowsable(false).setIsPlayable(true),
    )

    private fun item(id: String, metadata: MediaMetadata.Builder) = MediaItem.Builder().setMediaId(id).setMediaMetadata(metadata.build()).build()

    companion object {
        const val QUEUE = "queue"
        private const val ROOT = "root"
        private const val CONTINUE = "continue"
        private const val PLAYLISTS = "playlists"
        private const val LIKED = "liked"
        private const val PLAYLIST = "playlist/"
        private const val SEARCH = "search/"

        /** Nobody scrolls further while driving, and more does not fit into one answer. */
        private const val MAX_ENTRIES = 100
    }
}
