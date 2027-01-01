package io.github.heartsantor.mytube.data.remote

import io.github.heartsantor.mytube.model.MediaItemRef
import io.github.heartsantor.mytube.model.Video
import kotlinx.serialization.json.JsonElement

enum class SearchType(internal val code: Long) { VIDEOS(1), CHANNELS(2), PLAYLISTS(3), MOVIES(4), SHORTS(9) }

enum class SearchDate(internal val code: Long) { TODAY(2), THIS_WEEK(3), THIS_MONTH(4), THIS_YEAR(5) }

/** Under 3, from 3 to 20, and over 20 minutes. */
enum class SearchDuration(internal val code: Long) { SHORT(4), MEDIUM(5), LONG(2) }

/** There is more, such as 360° and 3D, but the player cannot show that as it is meant. */
enum class SearchFeature(internal val field: Int) {
    LIVE(8), UHD_4K(14), HD(4), SUBTITLES(5), CREATIVE_COMMONS(6), HDR(25), LOCATION(23)
}

enum class SearchOrder(internal val code: Long?) { RELEVANCE(null), POPULARITY(3) }

data class SearchOptions(
    val type: SearchType? = null,
    val date: SearchDate? = null,
    val duration: SearchDuration? = null,
    val features: Set<SearchFeature> = emptySet(),
    val order: SearchOrder = SearchOrder.RELEVANCE,
    /** Search for exactly what was typed, without YouTube's spelling correction. */
    val exact: Boolean = false,
) {
    /** The filters in YouTube's own form, null when there are none. */
    internal fun encode(): String? = Proto.encode {
        order.code?.let { number(1, it) }
        if (type != null || date != null || duration != null || features.isNotEmpty()) {
            message(2) {
                date?.let { number(1, it.code) }
                type?.let { number(2, it.code) }
                duration?.let { number(3, it.code) }
                features.map { it.field }.sorted().forEach { number(it, 1) }
            }
        }
        if (exact) message(8) { number(1, 1) }
    }.ifEmpty { null }
}

/** One page of search results in YouTube's order, without the Shorts that came between them. */
class SearchResult(
    val items: List<MediaItemRef>,
    /** Empty when only Shorts were asked for; they are the [items] then. */
    val shorts: List<Video>,
    /** "Did you mean …": the results are for what was typed. */
    val suggestion: String?,
    /** YouTube has searched for this instead. [SearchOptions.exact] forces the typed text. */
    val corrected: String?,
    val next: (suspend () -> SearchResult)?,
    /** The last videos of the channel that was searched for, if it was one. */
    val ofChannel: List<Video> = emptyList(),
)

/** What one answer to a search holds. */
internal class SearchPage(answer: JsonElement, options: SearchOptions, now: Long = System.currentTimeMillis()) {
    private val page = InnerTubeItems.page(answer, now)
    private val shortsApart = options.type != SearchType.SHORTS
    val items = page.items.filterNot { shortsApart && it is Video && it.isShort }
    val shorts = page.items.filterIsInstance<Video>().filter { shortsApart && it.isShort }
    val ofChannel = InnerTubeItems.videosBesideSearch(answer, now)
    val next = page.next
    val suggestion = answer.at("contents").find("didYouMeanRenderer").string(CORRECTED)
    val corrected = answer.at("contents").find("showingResultsForRenderer").string(CORRECTED)

    private companion object {
        const val CORRECTED = "correctedQueryEndpoint.searchEndpoint.query"
    }
}
