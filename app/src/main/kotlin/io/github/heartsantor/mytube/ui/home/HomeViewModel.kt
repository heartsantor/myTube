package io.github.heartsantor.mytube.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.data.WatchedVideo
import io.github.heartsantor.mytube.data.remote.Topic
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.ui.PagedList
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** @param asksForTopics somebody is here for the first time and has not been asked yet */
data class HomeExtras(val unfinished: List<WatchedVideo>, val asksForTopics: Boolean)

/** Home on everything that is touched. Televisions have rows instead, see [TvHomeViewModel]. */
class HomeViewModel(container: AppContainer) : ViewModel() {
    private val library = container.library
    private val feeds = container.feeds

    val feed = HomeFeed(viewModelScope, feeds::last, feeds::keep, feeds::country, feeds::forYou, feeds::shorts)

    /** Null until read. */
    val extras = combine(library.unfinished(), feeds.asksForTopics, ::HomeExtras)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private class Opened(val videos: PagedList<Video>, val country: String, val at: Long)

    private val opened = HashMap<HomeList, Opened>()

    init {
        // Without the history, nothing may remind of it any more.
        viewModelScope.launch {
            library.historyIsEmpty.drop(1).filter { it }.collect {
                opened.clear()
                feed.forget()
            }
        }
        // They can also be chosen in the settings.
        viewModelScope.launch { feeds.topicChoice.drop(1).collect { feed.rebuild() } }
    }

    /** One of the lists other than [HomeList.All], loaded when it is opened for the first time. */
    fun videos(list: HomeList): PagedList<Video> {
        val known = opened[list]?.takeIf { it.country == feeds.country }
        return (known ?: Opened(PagedList(viewModelScope, Video::key) { feeds.firstPage(list) }, feeds.country, System.currentTimeMillis()))
            .also { opened[list] = it }.videos
    }

    /** Somebody chooses [list]. Returns whether it starts anew because it was opened too long ago. */
    fun forgetIfOld(list: HomeList): Boolean {
        val isOld = (opened[list] ?: return false).let { System.currentTimeMillis() - it.at !in 0..KEEP_MS }
        if (isOld) opened -= list
        return isOld
    }

    fun chooseTopics(topics: List<Topic>) {
        viewModelScope.launch { feeds.chooseTopics(topics) }
    }

    private companion object {
        val KEEP_MS = TimeUnit.MINUTES.toMillis(30)
    }
}
