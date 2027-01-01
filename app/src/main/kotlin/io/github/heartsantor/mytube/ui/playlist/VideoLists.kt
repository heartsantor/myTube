package io.github.heartsantor.mytube.ui.playlist

import androidx.annotation.StringRes
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.local.PlaylistSort
import io.github.heartsantor.mytube.data.remote.ResultPage
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.VideoProgress
import io.github.heartsantor.mytube.model.isWatched
import java.text.Collator

enum class VideoFilter(@StringRes val label: Int) {
    ALL(R.string.filter_all),
    VIDEOS(R.string.filter_videos),
    SHORTS(R.string.nav_shorts),
    LIVE(R.string.tab_live),
    UNWATCHED(R.string.filter_unwatched),
    ;

    fun allows(video: Video, progress: VideoProgress?): Boolean = when (this) {
        ALL -> true
        VIDEOS -> !video.isShort
        SHORTS -> video.isShort
        LIVE -> video.isLive
        UNWATCHED -> !progress.isWatched
    }
}

/** Leaves out filters that would show everything or nothing. Empty when there is no choice left. */
fun usefulFilters(
    videos: List<Video>,
    candidates: List<VideoFilter>,
    progress: Map<String, VideoProgress> = emptyMap(),
): List<VideoFilter> {
    val useful = candidates.filter { filter ->
        filter == VideoFilter.ALL || videos.count { filter.allows(it, progress[it.id]) } in 1 until videos.size
    }
    return if (useful.size > 1) useful else emptyList()
}

/** True with [text] in the title or the name of the channel. */
fun Video.matches(text: String): Boolean = title.contains(text, ignoreCase = true) || channelName.contains(text, ignoreCase = true)

/**
 * The receiver is in the user's own order. Whatever is unknown about a video puts it at the end.
 *
 * @param addedAt when each video came into the list. Videos added together share the time and stay in their order.
 */
fun List<Video>.sortedFor(sort: PlaylistSort, addedAt: Map<String, Long>): List<Video> = when (sort) {
    PlaylistSort.MANUAL -> this
    PlaylistSort.ADDED_NEWEST -> sortedByDescending { addedAt[it.id] ?: 0 }
    PlaylistSort.ADDED_OLDEST -> asReversed().sortedBy { addedAt[it.id] ?: 0 }
    PlaylistSort.PUBLISHED_NEWEST -> sortedByDescending { it.publishedAt ?: Long.MIN_VALUE }
    PlaylistSort.PUBLISHED_OLDEST -> sortedBy { it.publishedAt ?: Long.MAX_VALUE }
    PlaylistSort.POPULAR -> sortedByDescending { it.views }
    PlaylistSort.TITLE -> sortedWith(compareBy(Collator.getInstance()) { it.title })
    PlaylistSort.SHORTEST -> sortedBy { if (it.durationSec > 0) it.durationSec else Long.MAX_VALUE }
}

fun <T> List<T>.moved(from: Int, to: Int): List<T> = toMutableList().apply { add(to, removeAt(from)) }

/** Everything from this page on, each video once. Some lists never end, so it stops at [max]. */
suspend fun ResultPage<Video>.allVideos(max: Int, onProgress: (Int) -> Unit = {}): List<Video> {
    val videos = LinkedHashMap<String, Video>()
    var page: ResultPage<Video>? = this
    while (page != null) {
        val before = videos.size
        page.items.forEach { videos.putIfAbsent(it.id, it) }
        onProgress(videos.size.coerceAtMost(max))
        page = if (videos.size in before + 1 until max) page.next?.invoke() else null
    }
    return videos.values.take(max)
}
