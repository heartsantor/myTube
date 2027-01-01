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
    val error: Throwable? = null,
    val hasMore: Boolean = false,
)

/** Loads a list page by page and keeps what has been loaded so far. */
class PagedList<T>(
    private val scope: CoroutineScope,
    private val key: (T) -> Any,
    /** Drops the oldest items beyond this, for lists that never end such as a live chat. */
    private val keepLast: Int = Int.MAX_VALUE,
    private val first: suspend () -> ResultPage<T>,
) {
    private val _state = MutableStateFlow(PagedState<T>())
    val state = _state.asStateFlow()

    private var next: (suspend () -> ResultPage<T>)? = null
    private var job: Job? = null

    init {
        refresh()
    }

    fun refresh() {
        job?.cancel()
        next = null
        _state.value = PagedState()
        load(first)
    }

    fun loadMore() {
        if (job?.isActive == true) return
        // After a failed first page there is no next one yet, so this also serves as "try again".
        load(next ?: first.takeIf { _state.value.items.isEmpty() && _state.value.error != null } ?: return)
    }

    private fun load(page: suspend () -> ResultPage<T>) {
        _state.update { it.copy(loading = true, error = null) }
        job = scope.launch {
            try {
                val result = page()
                next = result.next
                _state.update {
                    // YouTube repeats items across pages, and list keys have to be unique.
                    it.copy((it.items + result.items).distinctBy(key).takeLast(keepLast), loading = false, hasMore = result.next != null)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e) }
            }
        }
    }
}
