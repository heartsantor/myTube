package io.github.heartsantor.mytube.player

import androidx.media3.common.Player
import io.github.heartsantor.mytube.data.remote.SkipSegment
import io.github.heartsantor.mytube.data.settings.SegmentAction
import io.github.heartsantor.mytube.data.settings.SegmentCategory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Jumps over sponsors and the like, or offers to do so. */
internal class SegmentSkipper(
    private val player: Player,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<PlaybackState>,
    private val actionFor: (SegmentCategory) -> SegmentAction,
) {
    private val dismissed = mutableSetOf<String>()
    private var noticeJob: Job? = null

    fun reset() {
        dismissed.clear()
        noticeJob?.cancel()
    }

    /** Returns the position at which something changes next, or null if nothing more is to come. */
    fun check(positionMs: Long): Long? {
        val segments = state.value.marks.segments
        val current = segmentAt(positionMs, segments, dismissed)
        val action = current?.let { actionFor(it.category) }
        if (current != null && action == SegmentAction.SKIP) {
            skip(current)
            state.update { it.copy(skipped = current) }
            noticeJob?.cancel()
            noticeJob = scope.launch {
                delay(NOTICE_MS)
                state.update { it.copy(skipped = null) }
            }
            return nextSegmentChange(current.endMs, segments)
        }
        val offer = current.takeIf { action == SegmentAction.ASK }
        if (state.value.offeredSkip != offer) state.update { it.copy(offeredSkip = offer) }
        return nextSegmentChange(positionMs, segments)
    }

    fun skip(segment: SkipSegment) {
        state.update { it.copy(offeredSkip = null) }
        player.seekTo(segment.endMs)
    }

    fun undo() {
        val segment = state.value.skipped ?: return
        dismissed += segment.id
        state.update { it.copy(skipped = null) }
        player.seekTo(segment.startMs)
    }

    private companion object {
        const val NOTICE_MS = 4_000L
    }
}

/** Jumps are not exact to the millisecond, so landing just before the end of a segment must not skip it again. */
private const val END_GUARD_MS = 1_000L

internal fun segmentAt(positionMs: Long, segments: List<SkipSegment>, dismissed: Set<String>): SkipSegment? =
    segments.firstOrNull { positionMs >= it.startMs && positionMs < it.endMs - END_GUARD_MS && it.id !in dismissed }

internal fun nextSegmentChange(positionMs: Long, segments: List<SkipSegment>): Long? =
    segments.flatMap { listOf(it.startMs, it.endMs - END_GUARD_MS) }.filter { it > positionMs }.minOrNull()
