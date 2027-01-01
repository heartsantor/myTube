package io.github.heartsantor.mytube.player

import android.util.Log
import io.github.heartsantor.mytube.model.Video
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

/**
 * Lets a mix or playlist go on while it plays: when few videos are left in the queue, the next part of its
 * [PlayQueue.source] is added. Each part is one request. A failed one is made again with the next video.
 *
 * @param ask the videos that come after the last known one
 */
internal suspend fun continueQueue(
    state: Flow<PlaybackState>,
    ask: suspend (OpenList) -> List<Video>,
    add: (source: OpenList, more: List<Video>) -> Unit,
) = state
    // The page of the video is there, so it really plays and does not only wait in the small player.
    .filter { it.details != null }
    .map { Triple(it.queueSource, it.queue.getOrNull(it.queueIndex)?.id, it.needsMore) }
    .distinctUntilChanged()
    .collect { (source, _, needsMore) ->
        if (source == null || !needsMore) return@collect
        try {
            add(source, ask(source))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Queue", "Could not continue ${source.id}", e)
        }
    }

/** Somebody who repeats the queue wants to hear the same videos again. */
private val PlaybackState.needsMore get() = queue.size - queueIndex <= FEW_LEFT && repeatMode != RepeatMode.ALL

/** Including the one that plays. Enough to have the next part long before it is needed. */
private const val FEW_LEFT = 4
