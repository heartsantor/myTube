package io.github.heartsantor.mytube.ui.subscriptions

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.local.SubscriptionEntity
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.VideoProgress
import io.github.heartsantor.mytube.model.isWatched
import java.util.concurrent.TimeUnit

enum class FeedFilter(@StringRes val label: Int) {
    ALL(R.string.filter_all),
    TODAY(R.string.today),
    VIDEOS(R.string.filter_videos),
    SHORTS(R.string.nav_shorts),
    LIVE(R.string.tab_live),
    CONTINUE(R.string.continue_watching),
    UNWATCHED(R.string.filter_unwatched),
}

/** The stored uploads, sorted into what the page shows in different ways. */
@Immutable
data class Feed(
    /** Newest first. */
    val videos: List<Video> = emptyList(),
    val shorts: List<Video> = emptyList(),
    /** Not started yet; the next one to start comes first. */
    val planned: List<Video> = emptyList(),
    /** There would be something to show, but the user does not want to see any of it. */
    val allHidden: Boolean = false,
) {
    val isEmpty get() = videos.isEmpty() && shorts.isEmpty() && planned.isEmpty()
}

/** What the user does not want to see in the feed. A filter that asks for it shows it all the same. */
data class FeedHiding(
    val watched: Boolean = false,
    val started: Boolean = false,
    val live: Boolean = false,
    val planned: Boolean = false,
) {
    /** Only the one most people use. */
    val onlyWatched get() = this == FeedHiding(watched = true)

    fun hides(video: Video, seen: VideoProgress?, filter: FeedFilter) =
        watched && seen.isWatched ||
            started && seen.isStarted && !seen.isWatched && filter != FeedFilter.CONTINUE ||
            live && video.isLive && filter != FeedFilter.LIVE ||
            planned && video.isUpcoming && filter != FeedFilter.LIVE
}

val Settings.feedHiding get() = FeedHiding(hideWatchedInFeed, hideStartedInFeed, hideLiveInFeed, hidePlannedInFeed)

/** @param today when the day began */
fun feedOf(
    stored: List<Video>,
    filter: FeedFilter,
    progress: Map<String, VideoProgress>,
    hiding: FeedHiding,
    today: Long,
): Feed {
    val wanted = stored.filter { video ->
        val seen = progress[video.id]
        when (filter) {
            FeedFilter.ALL -> true
            FeedFilter.TODAY -> video.isLive || (video.publishedAt ?: 0L) in today..<today + TimeUnit.DAYS.toMillis(1)
            FeedFilter.VIDEOS -> !video.isShort && !video.isLive && !video.isUpcoming
            FeedFilter.SHORTS -> video.isShort
            FeedFilter.LIVE -> video.isLive || video.isUpcoming
            FeedFilter.CONTINUE -> seen.isStarted && !seen.isWatched
            FeedFilter.UNWATCHED -> !seen.isStarted && !video.isUpcoming
        }
    }
    val shown = wanted.filterNot { hiding.hides(it, progress[it.id], filter) }
    val (planned, published) = shown.partition(Video::isUpcoming)
    val (shorts, videos) = published.partition(Video::isShort)
    return Feed(videos, shorts, planned.sortedBy(Video::publishedAt), allHidden = shown.isEmpty() && wanted.isNotEmpty())
}

/** A look at the first seconds does not count. */
private val VideoProgress?.isStarted get() = this != null && positionMs > 15_000

/** What the list shows from top to bottom. */
sealed interface FeedPart {
    data class Videos(val videos: List<Video>) : FeedPart
    data class Planned(val videos: List<Video>) : FeedPart
    data class Shorts(val videos: List<Video>) : FeedPart

    /** Between what came since the last visit and what was already there. */
    data object UpToDate : FeedPart
}

/**
 * Puts planned videos and Shorts as rows between the videos.
 *
 * @param few how many videos come before the first row and between two rows
 * @param seenUntil what was published up to then was shown in an earlier visit; 0 when there was none
 */
fun Feed.arrange(few: Int, seenUntil: Long): List<FeedPart> {
    val rows = listOfNotNull(
        if (planned.isEmpty()) null else FeedPart.Planned(planned),
        if (shorts.isEmpty()) null else FeedPart.Shorts(shorts),
    ).mapIndexed { i, row -> minOf((i + 1) * few, videos.size) to row }
    val firstSeen = videos.indexOfFirst { (it.publishedAt ?: Long.MAX_VALUE) <= seenUntil }
    val line = if (firstSeen > 0) listOf(firstSeen to FeedPart.UpToDate) else emptyList()

    var from = 0
    return buildList {
        (rows + line).sortedBy { (at, _) -> at }.forEach { (at, part) ->
            if (at > from) add(FeedPart.Videos(videos.subList(from, at)))
            add(part)
            from = at
        }
        if (from < videos.size) add(FeedPart.Videos(videos.subList(from, videos.size)))
    }
}

/** Channels with uploads that came after the last look at the channel and have not been opened. */
fun channelsWithNews(channels: List<SubscriptionEntity>, stored: List<Video>, opened: Set<String>): Set<String> {
    val since = channels.associate { it.channelId to maxOf(it.visitedAt, it.subscribedAt) }
    return stored.filter { video ->
        val time = video.publishedAt ?: return@filter false
        time > (since[video.channelId] ?: Long.MAX_VALUE) && video.id !in opened && !video.isUpcoming
    }.mapTo(HashSet(), Video::channelId)
}

/** Channels with something new first, then the ones watched most, then the active ones. */
fun stripOrder(
    channels: List<SubscriptionEntity>,
    withNews: Set<String>,
    watched: Map<String, Int>,
    newest: Map<String, Long>,
): List<String> = channels.map { it.channelId }.sortedWith(
    compareByDescending<String> { it in withNews }
        .thenByDescending { watched[it] ?: 0 }
        .thenByDescending { newest[it] ?: 0L },
)

/** How many videos of each channel were watched. The argument is the channel of each video. */
fun countByChannel(watched: Map<String, String>): Map<String, Int> = watched.values.groupingBy { it }.eachCount()
