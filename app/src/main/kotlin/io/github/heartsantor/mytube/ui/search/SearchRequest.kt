package io.github.heartsantor.mytube.ui.search

import io.github.heartsantor.mytube.data.remote.SearchDate
import io.github.heartsantor.mytube.data.remote.SearchDuration
import io.github.heartsantor.mytube.data.remote.SearchFeature
import io.github.heartsantor.mytube.data.remote.SearchOptions
import io.github.heartsantor.mytube.data.remote.SearchOrder
import io.github.heartsantor.mytube.data.remote.SearchType
import kotlinx.serialization.Serializable

/** The pills above the results. What has been watched is looked up on the device. */
enum class SearchKind {
    ALL, VIDEOS, SHORTS, CHANNELS, PLAYLISTS, LIVE, RECENT, UNWATCHED, WATCHED;

    /** What YouTube is asked for. It knows nothing about the history. */
    val asked get() = if (this == UNWATCHED) VIDEOS else this
}

/** What the filter sheet offers. */
@Serializable
data class SearchFilters(
    val date: SearchDate? = null,
    val duration: SearchDuration? = null,
    val features: Set<SearchFeature> = emptySet(),
    val order: SearchOrder = SearchOrder.RELEVANCE,
)

/** One search with everything that narrows it down. */
@Serializable
data class SearchRequest(
    val query: String,
    val kind: SearchKind = SearchKind.ALL,
    val filters: SearchFilters = SearchFilters(),
    /** Without YouTube's correction of the spelling. */
    val exact: Boolean = false,
) {
    /** Channels and playlists have no upload date, length or features. */
    val findsVideos get() = kind != SearchKind.CHANNELS && kind != SearchKind.PLAYLISTS

    /** The filters that matter for this kind. The others are kept for when the user goes back to videos. */
    private val activeFilters get() = if (findsVideos) filters else SearchFilters(order = filters.order)

    val filterCount
        get() = with(activeFilters) {
            listOfNotNull(date, duration, order.takeIf { it != SearchOrder.RELEVANCE }).size + features.size
        }

    val options
        get() = with(activeFilters) {
            SearchOptions(
                type = when (kind) {
                    SearchKind.ALL -> null
                    SearchKind.VIDEOS, SearchKind.LIVE, SearchKind.RECENT, SearchKind.UNWATCHED, SearchKind.WATCHED -> SearchType.VIDEOS
                    SearchKind.SHORTS -> SearchType.SHORTS
                    SearchKind.CHANNELS -> SearchType.CHANNELS
                    SearchKind.PLAYLISTS -> SearchType.PLAYLISTS
                },
                // YouTube no longer sorts by date, it can only leave out what is older.
                date = if (kind == SearchKind.RECENT) minOf(date ?: SearchDate.THIS_WEEK, SearchDate.THIS_WEEK) else date,
                duration = duration,
                features = if (kind == SearchKind.LIVE) features + SearchFeature.LIVE else features,
                order = order,
                exact = exact,
            )
        }
}
