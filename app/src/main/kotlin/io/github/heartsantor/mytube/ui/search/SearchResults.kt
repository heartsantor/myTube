package io.github.heartsantor.mytube.ui.search

import io.github.heartsantor.mytube.data.ContentFilter
import io.github.heartsantor.mytube.data.remote.ResultPage
import io.github.heartsantor.mytube.data.remote.SearchResult
import io.github.heartsantor.mytube.data.settings.ShortsPlace
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.MediaItemRef
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.VideoProgress
import io.github.heartsantor.mytube.model.isWatched
import io.github.heartsantor.mytube.ui.PagedList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One entry in the list of results. */
sealed interface SearchRow {
    val key: String

    data class Item(val item: MediaItemRef) : SearchRow {
        override val key get() = item.key
    }

    /** The channel the user was probably looking for, with its last [videos]. */
    data class TopChannel(val channel: Channel, val videos: List<Video> = emptyList()) : SearchRow {
        override val key get() = channel.key
    }

    /** They stand side by side in one line. It keeps its [key] when some of them are hidden, or two lines could get the same. */
    data class Shorts(val videos: List<Video>, override val key: String = "shorts:" + videos.first().id) : SearchRow
}

/** What YouTube thinks of the spelling. */
data class Spelling(
    /** The results are for these words instead. */
    val corrected: String? = null,
    /** "Did you mean …" */
    val suggestion: String? = null,
)

/** The results of one search, as far as they have been scrolled. */
class SearchResults(val request: SearchRequest, scope: CoroutineScope, load: suspend (SearchRequest) -> SearchResult) {
    private val _spelling = MutableStateFlow(Spelling())
    val spelling = _spelling.asStateFlow()

    val rows = PagedList(scope, SearchRow::key) {
        val result = load(request)
        _spelling.value = Spelling(result.corrected, result.suggestion)
        page(result, isFirst = true)
    }

    private fun page(result: SearchResult, isFirst: Boolean): ResultPage<SearchRow> = ResultPage(
        searchRows(request, result.items, result.shorts, isFirst, result.ofChannel),
        result.next?.let { next -> { page(next(), isFirst = false) } },
    )
}

/** The videos somebody has opened that have all [words] in the title or the name of the channel. */
internal fun List<Video>.withWords(words: String): List<Video> {
    val each = words.split(' ').filter(String::isNotEmpty)
    return filter { video -> each.all { video.title.contains(it, ignoreCase = true) || video.channelName.contains(it, ignoreCase = true) } }
}

/** @param ofChannel the last videos of the channel that was probably searched for */
internal fun searchRows(
    request: SearchRequest,
    items: List<MediaItemRef>,
    shorts: List<Video>,
    isFirst: Boolean,
    ofChannel: List<Video> = emptyList(),
): List<SearchRow> {
    val top = if (isFirst && request.kind == SearchKind.ALL) topChannel(request.query, items) else null
    return buildList {
        if (top != null) add(SearchRow.TopChannel(top, ofChannel.filter { it.channelId == top.id }))
        items.forEach { if (it !== top) add(SearchRow.Item(it)) }
        // One or two would look lost in a line of their own.
        if (shorts.size >= 3) add(SHORTS_AFTER.coerceAtMost(size), SearchRow.Shorts(shorts.distinctBy(Video::id)))
    }
}

/** YouTube puts the channel first when somebody searches for it. Sometimes a video is above a channel with that very name. */
private fun topChannel(query: String, items: List<MediaItemRef>): Channel? =
    items.firstOrNull() as? Channel
        ?: items.take(5).filterIsInstance<Channel>().find { simplified(it.name) == simplified(query) }

private fun simplified(name: String) = name.filter(Char::isLetterOrDigit).lowercase()

/** Leaves out what the user has hidden. */
internal fun List<SearchRow>.allowedBy(filter: ContentFilter): List<SearchRow> = mapNotNull { row ->
    when (row) {
        is SearchRow.Item -> row.takeIf { filter.allows(it.item, ShortsPlace.SEARCH) }
        is SearchRow.TopChannel ->
            row.takeIf { filter.allows(it.channel) }?.copy(videos = row.videos.filter { filter.allows(it, ShortsPlace.SEARCH) })
        is SearchRow.Shorts -> row.videos.filter { filter.allows(it, ShortsPlace.SEARCH) }.takeIf { it.isNotEmpty() }?.let { row.copy(videos = it) }
    }
}

internal fun List<SearchRow>.unwatched(progress: Map<String, VideoProgress>): List<SearchRow> =
    filter { row -> row is SearchRow.Item && !progress[(row.item as? Video)?.id].isWatched }

private const val SHORTS_AFTER = 3
