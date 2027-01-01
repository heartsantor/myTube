package io.github.heartsantor.mytube.ui.shorts

import io.github.heartsantor.mytube.data.remote.ResultPage
import io.github.heartsantor.mytube.model.Video
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal typealias ShortsPageLoader = suspend () -> ResultPage<Video>

/**
 * Collects the Shorts to show, without end.
 *
 * @param related Shorts that fit to the one with this id
 * @param popular for somebody about whom nothing is known
 * @param watched ids of what has been seen already
 * @param allows false for what the user never wants to see
 */
internal class ShortsFeed(
    private val related: suspend (videoId: String) -> ResultPage<Video>,
    private val popular: ShortsPageLoader,
    private val watched: () -> Set<String>,
    private val allows: (Video) -> Boolean,
) {
    private val _list = MutableStateFlow(ShortsList())
    val list = _list.asStateFlow()

    private var next: ShortsPageLoader? = null
    private var inOrder = false
    private var own = emptyList<Video>()

    /**
     * Begins with Shorts that are known already.
     *
     * @param channel the list of the channel they come from, which then goes on first
     */
    fun startWith(videos: List<Video>, channel: ShortsPageLoader? = null) {
        _list.value = ShortsList().plus(videos)
        own = emptyList()
        next = channel
        inOrder = channel != null
    }

    /**
     * Begins with what fits to [seed].
     *
     * @param own new Shorts of subscribed channels; the first one is there at once
     */
    fun startMixed(seed: String?, own: List<Video>) {
        startWith(own.take(1))
        this.own = own.drop(1)
        next = if (seed == null) popular else { { related(seed) } }
    }

    /** Loads until there is something new to see. */
    suspend fun more() {
        val before = count()
        repeat(MAX_PAGES) {
            val last = _list.value.videos.lastOrNull()?.id
            val page = (next ?: if (last == null) popular else { { related(last) } })()
            add(page.items)
            // A channel that has been hidden meanwhile is not worth reading to its end.
            next = page.next.takeIf { !inOrder || page.items.any(allows) }
            if (next == null) inOrder = false
            if (count() > before) return
        }
        _list.update(ShortsList::plusLater)
    }

    private fun add(found: List<Video>) {
        if (inOrder) return _list.update { it.plusInOrder(found) }
        val mixed = mixShorts(found, own)
        own = own.drop((found.size + OWN_EVERY - 1) / OWN_EVERY)
        _list.update { it.plus(mixed, watched()) }
    }

    fun learn(video: Video) = _list.update { it.with(video) }

    private fun count() = _list.value.videos.count(allows)

    private companion object {
        const val MAX_PAGES = 4
    }
}
