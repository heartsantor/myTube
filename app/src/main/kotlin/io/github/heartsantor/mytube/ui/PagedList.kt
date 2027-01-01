package io.github.heartsantor.mytube.ui

import io.github.heartsantor.mytube.data.remote.ResultPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PagedState<T>(
    val items: List<T> = emptyList(),
    val loading: Boolean = true,
    /** The list is being loaded again; the old [items] stay until the new ones are here. */
    val refreshing: Boolean = false,
    val error: Throwable? = null,
    val hasMore: Boolean = false,
)

/** Loads a list page by page and keeps what has been loaded so far. */
class PagedList<T>(
    private val scope: CoroutineScope,
    private val key: (T) -> Any,
    /** Shown until the first page is here. */
    initial: List<T> = emptyList(),
    private val first: suspend () -> ResultPage<T>,
) {
    private val _state = MutableStateFlow(PagedState(initial))
    val state = _state.asStateFlow()

    private var next: (suspend () -> ResultPage<T>)? = null
    private var job: Job? = null

    init {
        refresh()
    }

    fun refresh() {
        job?.cancel()
        load(first, replace = true)
    }

    fun loadMore() {
        if (job?.isActive == true) return
        val page = next
        when {
            page != null -> load(page, replace = false)
            // After a failed first page there is no next one yet, so this also serves as "try again".
            _state.value.error != null -> refresh()
        }
    }

    /** Goes on until there are [count] items or no more. */
    suspend fun loadUpTo(count: Int) {
        job?.join()
        while (state.value.hasMore && state.value.items.size < count) {
            val before = state.value.items.size
            loadMore()
            job?.join()
            // An error, or a page that only repeats what is here already.
            if (state.value.items.size == before) return
        }
    }

    private fun load(page: suspend () -> ResultPage<T>, replace: Boolean) {
        _state.update { it.copy(loading = true, refreshing = replace && it.items.isNotEmpty(), error = null) }
        job = scope.launch {
            try {
                val result = page()
                next = result.next
                _state.update {
                    val items = if (replace) result.items else it.items + result.items
                    // YouTube repeats items across pages, and list keys have to be unique.
                    PagedState(items.distinctBy(key), loading = false, hasMore = result.next != null)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, refreshing = false, error = e) }
            }
        }
    }
}
