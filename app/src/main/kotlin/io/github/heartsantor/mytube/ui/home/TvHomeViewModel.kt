package io.github.heartsantor.mytube.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.data.WatchedVideo
import io.github.heartsantor.mytube.data.remote.Topic
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.ui.PagedList
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One row on the television. */
sealed interface TvRow {
    data object Question : TvRow
    data class Unfinished(val videos: List<WatchedVideo>) : TvRow
    data class ForYou(val videos: List<Video>) : TvRow
    data class FromChannels(val videos: List<Video>) : TvRow
    data class About(val list: HomeList) : TvRow
}

class TvHomeViewModel(container: AppContainer) : ViewModel() {
    private val library = container.library
    private val feeds = container.feeds
    private val liked = MutableStateFlow<List<Topic>?>(null)
    private val _topics = MutableStateFlow(emptyMap<HomeList, PagedList<Video>>())

    private val lists = combine(feeds.ownTopics, liked) { own, liked -> liked?.let { topicLists(own, it) } }

    /** The rows that have been loaded so far, or are on their way. */
    val topics = _topics.asStateFlow()

    private var loadedAt = 0L
    private var loadedFor = ""

    /** Null until read, so that no row comes in above the others later. */
    val rows = combine(
        feeds.asksForTopics, library.unfinished(), library.forYou(), library.feed(group = null), lists,
    ) { asks, unfinished, forYou, uploads, lists ->
        lists?.let {
            listOfNotNull(
                TvRow.Question.takeIf { asks },
                unfinished.ifEmpty { null }?.let(TvRow::Unfinished),
                forYou.ifEmpty { null }?.let(TvRow::ForYou),
                uploads.filterNot(Video::isShort).take(MAX_UPLOADS).ifEmpty { null }?.let(TvRow::FromChannels),
            ) + lists.map(TvRow::About)
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        // The rows only change places, so what they show can stay.
        viewModelScope.launch { feeds.topicChoice.drop(1).collect { liked.value = feeds.likedTopics() } }
    }

    /** Only called for rows that come into view, because every topic is a request of its own. */
    fun load(list: HomeList) = _topics.update { lists ->
        if (list in lists) lists else lists + (list to PagedList(viewModelScope, Video::key) { feeds.firstPage(list) })
    }

    /** True as long as there is nothing in [row] yet that could take the focus. */
    fun isLoading(row: TvRow?): Boolean {
        if (row !is TvRow.About) return false
        val list = _topics.value[row.list]?.state?.value ?: return true
        return list.loading && list.items.isEmpty()
    }

    /** Forgets the topics. Those in view are loaded again. */
    fun reload() {
        loadedAt = System.currentTimeMillis()
        loadedFor = feeds.country
        viewModelScope.launch {
            liked.value = feeds.likedTopics()
            _topics.value = emptyMap()
        }
    }

    fun reloadIfOld() {
        viewModelScope.launch { feeds.findUploads() }
        if (feeds.country != loadedFor || System.currentTimeMillis() - loadedAt !in 0..KEEP_MS) reload()
    }

    fun chooseTopics(topics: List<Topic>) {
        viewModelScope.launch { feeds.chooseTopics(topics) }
    }

    private companion object {
        const val MAX_UPLOADS = 30

        /** After a long film the rows are still the same. */
        val KEEP_MS = TimeUnit.HOURS.toMillis(4)
    }
}
