package io.github.heartsantor.mytube.player

import android.util.Log
import io.github.heartsantor.mytube.data.ChannelSettings
import io.github.heartsantor.mytube.data.LibraryRepository
import io.github.heartsantor.mytube.data.local.ChannelSettingsEntity
import io.github.heartsantor.mytube.data.remote.SponsorBlock
import io.github.heartsantor.mytube.data.remote.VideoMarks
import io.github.heartsantor.mytube.data.settings.SettingsStore
import io.github.heartsantor.mytube.model.Video
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async

/** Enough to begin. The page of the video follows. */
internal class EarlyStart(val early: EarlySource, val channel: ChannelSettingsEntity?, val startMs: Long)

/** A video that only has to be handed to the player. [marks] gives what viewers have marked in it, which may still be on its way. */
internal class PreparedVideo(
    val loaded: LoadedVideo,
    val channel: ChannelSettingsEntity?,
    val startMs: Long,
    val marks: suspend () -> VideoMarks,
)

/** Collects what playback needs: the streams, the marks of viewers, and what this device remembers about the video. */
internal class VideoPreparer(
    private val loader: StreamLoader,
    private val sponsorBlock: SponsorBlock,
    private val library: LibraryRepository,
    private val channelSettings: ChannelSettings,
    private val settings: SettingsStore,
    private val scope: CoroutineScope,
) {
    /**
     * @param startMs null continues where the user stopped last time
     * @param fresh what is still known about the video did not play
     * @param onEarly see [StreamLoader.load]
     */
    suspend fun prepare(video: Video, startMs: Long?, fresh: Boolean = false, onEarly: ((EarlyStart) -> Unit)? = null): PreparedVideo {
        val known = if (video.channelId.isEmpty()) null else channelSettings.get(video.channelId)
        // Both answers take a moment, so the marks are asked for at the same time as the video.
        val early = if (known?.sponsorBlock ?: settings.current.sponsorBlock) scope.async { marks(video) } else null
        try {
            val from = startMs ?: if (settings.current.resumePlayback) library.resumePosition(video.id) else 0
            val loaded = loader.load(video, if (fresh) null else loader.known(video.id), onEarly?.let { { early -> it(EarlyStart(early, known, if (early.isLive) 0 else from)) } })
            val full = loaded.video
            return PreparedVideo(
                loaded = loaded,
                channel = if (full.channelId == video.channelId) known else channelSettings.get(full.channelId),
                startMs = if (full.isLive) 0 else from,
                // Somebody who switches SponsorBlock on during the video gets them as well.
                marks = { early?.await() ?: marks(full) },
            )
        } catch (e: Exception) {
            early?.cancel()
            throw e
        }
    }

    private suspend fun marks(video: Video): VideoMarks {
        if (video.isLive) return VideoMarks()
        return try {
            sponsorBlock.marks(video.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Playback must not depend on a server run by volunteers.
            Log.i("SponsorBlock", "No answer for ${video.id}", e)
            VideoMarks()
        }
    }
}
