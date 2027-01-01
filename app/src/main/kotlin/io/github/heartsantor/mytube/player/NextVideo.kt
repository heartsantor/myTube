package io.github.heartsantor.mytube.player

import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import io.github.heartsantor.mytube.model.Video
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/** Looks up the next video shortly before the current one is over, so that it follows without a gap. */
@OptIn(UnstableApi::class)
internal class NextVideo(
    private val player: ExoPlayer,
    private val scope: CoroutineScope,
    private val preparer: VideoPreparer,
) {
    /** The queue as it will be when the next video plays. */
    var queue: PlayQueue? = null
        private set
    private var lookup: Deferred<PreparedVideo?>? = null
    private var join = false
    private var joined: PreparedVideo? = null

    /**
     * Can be called again at any time; only a different video is looked up again.
     *
     * @param join lets the player go on to it by itself. Otherwise it only waits here.
     * @param onUnplayable is called when the video cannot be played, whatever is tried
     */
    fun prepare(queue: PlayQueue, join: Boolean, onUnplayable: (Video) -> Unit) {
        val video = queue.current ?: return clear()
        if (video.id != this.queue?.current?.id) {
            clear()
            lookup = scope.async {
                try {
                    preparer.prepare(video, startMs = null)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // When its turn comes it is tried again, and then the user gets to see the reason.
                    Log.i(TAG, "Could not prepare ${video.id}", e)
                    if (e.toPlaybackError().isOnlyThisVideo) scope.launch { onUnplayable(video) }
                    null
                }
            }
        }
        this.queue = queue
        this.join = join
        if (!join) leavePlayer() else if (joined == null) joinPlayer()
    }

    private fun joinPlayer() {
        val lookup = lookup ?: return
        scope.launch {
            val next = lookup.await() ?: return@launch
            if (this@NextVideo.lookup !== lookup || !join || joined != null) return@launch
            // Only a start from the beginning can follow without a gap.
            if (next.startMs > 0 || next.loaded.video.isLive) return@launch
            joined = next
            player.addMediaSource(next.loaded.source)
        }
    }

    private fun leavePlayer() {
        if (joined == null) return
        joined = null
        player.removeMediaItems(player.currentMediaItemIndex + 1, player.mediaItemCount)
    }

    /** The player has gone on by itself. Returns what it plays now. */
    fun takeJoined(): PreparedVideo? {
        val next = joined ?: return null
        player.removeMediaItems(0, player.currentMediaItemIndex)
        forget()
        return next
    }

    /** Hands over what is known about the video, or null if it was not prepared. */
    fun take(videoId: String): Deferred<PreparedVideo?>? {
        if (queue?.current?.id != videoId) {
            clear()
            return null
        }
        return lookup.also { forget() }
    }

    fun clear() {
        leavePlayer()
        lookup?.cancel()
        forget()
    }

    private fun forget() {
        queue = null
        lookup = null
        joined = null
    }

    private companion object {
        const val TAG = "NextVideo"
    }
}
