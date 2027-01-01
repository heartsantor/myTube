package io.github.heartsantor.mytube.player

import android.net.Network as AndroidNetwork
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.MediaSource
import io.github.heartsantor.mytube.data.remote.PlayerStreams
import io.github.heartsantor.mytube.data.remote.WatchExtras
import io.github.heartsantor.mytube.data.remote.WatchPage
import io.github.heartsantor.mytube.data.remote.YouTubeRepository
import io.github.heartsantor.mytube.data.remote.YouTubeRepository.Companion.asHtml
import io.github.heartsantor.mytube.data.remote.recentlyUsed
import io.github.heartsantor.mytube.model.Chapter
import io.github.heartsantor.mytube.model.Video
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.exceptions.ContentNotSupportedException
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem

/** A video with everything that is needed to play it and to show its page. */
@OptIn(UnstableApi::class)
internal class LoadedVideo(val video: Video, val details: VideoDetails, val source: MediaSource)

/** What the player needs to begin, before the page of the video is complete. */
@OptIn(UnstableApi::class)
internal class EarlySource(val source: MediaSource, val isLive: Boolean)

/**
 * Looks up a video and prepares it for the player, all in the background.
 *
 * @param cached an answer from before, as long as its links have not expired
 * @param fetch asks YouTube. The only place where the player gets data from there. It hands over the streams
 * as soon as it has them, on any thread.
 */
@OptIn(UnstableApi::class)
internal class StreamLoader(
    private val mediaSources: MediaSources,
    private val network: Network,
    private val cached: (videoId: String) -> WatchPage?,
    private val fetch: suspend (videoId: String, onStreams: (PlayerStreams) -> Unit) -> WatchPage,
) {
    /** The network over which a video was looked up. */
    private val askedOver = recentlyUsed<String, AndroidNetwork?>(20)

    val joined = JoinedStreams()

    /** What is still known about a video, so that YouTube is not asked again. Links only work on the network they were sent to. */
    fun known(videoId: String): WatchPage? = cached(videoId)?.takeIf { askedOver[videoId] == network.connection?.network }

    /**
     * @param video what is known so far; it fills the gaps in the answer
     * @param known see [StreamLoader.known]
     * @param onEarly is called at most once, on a background thread, when playing can begin before the rest is
     * there. The result then has the same source.
     */
    suspend fun load(
        video: Video,
        known: WatchPage? = null,
        onEarly: ((EarlySource) -> Unit)? = null,
    ): LoadedVideo = withContext(Dispatchers.Default) {
        var early: MediaSource? = null
        val over = network.connection?.network
        val page = known ?: fetch(video.id) { streams ->
            if (onEarly == null || early != null) return@fetch
            joined.note(video.id, offered = !streams.isLive && streams.hlsUrl != null)
            val source = StreamSources.from(streams, joined.areBetter)?.let { mediaSources.create(it, video) } ?: return@fetch
            early = source
            onEarly(EarlySource(source, streams.isLive))
        }.also { askedOver[video.id] = over }
        val info = page.info
        joined.note(video.id, offered = !info.hlsUrl.isNullOrEmpty())
        val full = YouTubeRepository.toVideo(info).let {
            it.copy(channelAvatar = it.channelAvatar ?: video.channelAvatar, isShort = video.isShort || it.isShort)
        }
        val source = early
            ?: StreamSources.from(info, joined.areBetter)?.let { mediaSources.create(it, full) }
            ?: throw ContentNotSupportedException("No playable stream")
        LoadedVideo(full, details(info, page.extras, full), source)
    }

    private fun details(info: StreamInfo, extras: WatchExtras, video: Video) = VideoDetails(
        descriptionHtml = info.description.asHtml(),
        likes = info.likeCount,
        channelSubscribers = info.uploaderSubscriberCount,
        channelVerified = info.isUploaderVerified,
        category = info.category.orEmpty(),
        chapters = info.streamSegments.map { Chapter(it.title, it.startTimeSeconds * 1000L, it.previewUrl) }.ifEmpty { extras.autoChapters },
        related = info.relatedItems.filterIsInstance<StreamInfoItem>().map(YouTubeRepository::toVideo),
        // Small frames are enough for the seek preview and load at once.
        frames = info.previewFrames.filter { it.frameWidth in 80..200 && it.durationPerFrame > 0 }
            .maxByOrNull { it.frameWidth },
        portrait = info.videoOnlyStreams.firstOrNull()?.let { it.height > it.width } ?: false,
        liveChat = info.liveChatContinuation.takeIf { video.isLive },
        extras = extras,
    )
}
