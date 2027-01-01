package io.github.heartsantor.mytube.player

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import io.github.heartsantor.mytube.data.LibraryRepository
import io.github.heartsantor.mytube.data.WatchTime
import io.github.heartsantor.mytube.model.Video
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Remembers how far a video was watched, and for how long by the clock. It holds on to the video it was started
 * with, so the last seconds never count for the next one.
 */
internal class WatchRecorder(
    private val player: Player,
    private val library: LibraryRepository,
    private val watchTime: WatchTime,
    private val scope: CoroutineScope,
) {
    private class Watched(val video: Video) {
        var stored = false

        /** False once it was not to be remembered, or was deleted from the history. Then it stays out until it is started again. */
        var wanted = true
        val lock = Mutex()
    }

    private var watched: Watched? = null
    private var countedUntil = 0L
    private var playing = false

    fun start(video: Video) {
        finish()
        watched = Watched(video)
        onPlayingChanged(player.isPlaying)
    }

    fun onPlayingChanged(isPlaying: Boolean) {
        if (!isPlaying) savePosition()
        countTime()
        playing = isPlaying
        library.setPlaying(watched?.video?.id.takeIf { isPlaying })
    }

    fun save() {
        savePosition()
        countTime()
    }

    /** @param endMs set when the player has gone on to the next video by itself: where the old one was over */
    fun finish(endMs: Long? = null) {
        if (endMs == null) savePosition() else store(endMs, endMs)
        countTime()
        watched = null
        playing = false
        library.setPlaying(null)
    }

    private fun countTime() {
        val now = SystemClock.elapsedRealtime()
        val ms = now - countedUntil
        countedUntil = now
        val watched = watched ?: return
        if (playing) record(watched) { watchTime.add(watched.video, ms) }
    }

    private fun savePosition() {
        val video = watched?.video ?: return
        if (player.currentMediaItem?.mediaId != video.id || player.playbackState == Player.STATE_IDLE) return
        if (player.currentTimeline.getWindow(player.currentMediaItemIndex, Timeline.Window()).isPlaceholder) return
        val duration = player.duration
        if (video.isLive) store(0, 0) else if (duration != C.TIME_UNSET) store(player.currentPosition, duration)
    }

    private fun store(positionMs: Long, durationMs: Long) {
        val watched = watched ?: return
        record(watched) {
            watched.wanted = library.saveProgress(watched.video, positionMs, durationMs, first = !watched.stored)
            watched.stored = true
        }
    }

    /** One after the other, because only the position shows whether the time still counts. */
    private fun record(watched: Watched, store: suspend () -> Unit) {
        scope.launch { watched.lock.withLock { if (watched.wanted) store() } }
    }
}
