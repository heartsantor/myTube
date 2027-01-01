package io.github.heartsantor.mytube.data.remote

import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.player.DashManifest
import io.github.heartsantor.mytube.player.DashSubtitle
import io.github.heartsantor.mytube.player.DashTrack
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.stream.AudioTrackType
import java.util.Locale

/** Everything needed to start playing, before the rest of the page is known. */
data class PlayerStreams(
    val videoId: String,
    val durationSec: Long,
    val isLive: Boolean,
    /** The only way to play a live stream, and a second one for everything else. */
    val hlsUrl: String?,
    val video: List<DashTrack>,
    val audio: List<DashTrack>,
    val subtitles: List<DashSubtitle>,
    /** The addresses stop working then. */
    val expiresAt: Long,
)

/** @property video what is known about it, with its start in `publishedAt` */
internal class NotStartedException(val video: Video, cause: ContentNotAvailableException) : ContentNotAvailableException(cause.message, cause)

/**
 * YouTube's answer for the player, read the same way as the library reads it, only earlier.
 *
 * It has to be exactly as expected. Anything else gives null from [streams], and the library, which
 * knows the exceptions and the reasons for errors, decides instead.
 *
 * @param cpn the random id of this playback that was sent along. The addresses are only valid with it.
 */
internal class PlayerResponse(body: String, private val videoId: String, private val cpn: String?) {
    private val answer = Json.parseToJsonElement(body)

    /** False for an error, a bot check or the answer for another video. */
    private val isPlayable = answer.string("playabilityStatus.status") == "OK" && answer.string("videoDetails.videoId") == videoId

    /** A premiere or a stream that is still to come, with the start as it is planned now. */
    fun planned(): Video? {
        if (answer.string("playabilityStatus.status") != "LIVE_STREAM_OFFLINE" || answer.string("videoDetails.videoId") != videoId) return null
        val start = answer.at("playabilityStatus.liveStreamability.liveStreamabilityRenderer.offlineSlate.liveStreamOfflineSlateRenderer")
            .long("scheduledStartTime") ?: return null
        return Video(
            id = videoId,
            title = answer.string("videoDetails.title").orEmpty(),
            channelId = answer.string("videoDetails.channelId").orEmpty(),
            channelName = answer.string("videoDetails.author").orEmpty(),
            publishedAt = start * 1000,
        )
    }

    fun streams(now: Long = System.currentTimeMillis()): PlayerStreams? {
        val lifetime = answer.long("streamingData.expiresInSeconds")
        if (!isPlayable || cpn == null || lifetime == null) return null
        // Such a stream has just ended and has no index yet.
        if (answer.isTrue("videoDetails.isPostLiveDvr")) return null

        val live = answer.at("playabilityStatus.liveStreamability") != null
        val duration = answer.long("videoDetails.lengthSeconds") ?: 0
        val formats = if (live) emptyList() else answer.list("streamingData.adaptiveFormats")
        if (formats.any { !hasPlainAddress(it) }) return null
        // The same sound once more with less difference between loud and quiet.
        val tracks = formats.filterNot { it.isTrue("isDrc") }.mapNotNull(::track)
        val (video, audio) = tracks.partition { it.mimeType.startsWith("video/") }
        val hls = answer.string("streamingData.hlsManifestUrl")
        if (if (live) hls == null else video.isEmpty() || audio.isEmpty() || duration <= 0) return null
        return PlayerStreams(
            videoId = videoId,
            durationSec = duration,
            isLive = live,
            hlsUrl = hls,
            video = video,
            audio = audio,
            subtitles = answer.list("captions.playerCaptionsTracklistRenderer.captionTracks").mapNotNull(::subtitle),
            expiresAt = now + lifetime * 1000,
        )
    }

    /** A signature or an "n" parameter would have to be worked out with YouTube's own script first. */
    private fun hasPlainAddress(format: JsonElement): Boolean {
        val url = format.string("url")?.toHttpUrlOrNull() ?: return false
        return url.queryParameter("n") == null && format.string("type") != "FORMAT_STREAM_TYPE_OTF"
    }

    private fun track(format: JsonElement): DashTrack? {
        val (mimeType, codec) = MIME_TYPE.find(format.string("mimeType").orEmpty())?.destructured ?: return null
        val itag = format.string("itag")?.takeIf { it !in BETWEEN_480P_AND_720P } ?: return null
        val initRange = range(format, "initRange") ?: return null
        val indexRange = range(format, "indexRange") ?: return null
        val audioTrack = format.string("audioTrack.id")
        return DashTrack(
            id = listOfNotNull(itag, audioTrack).joinToString("-"),
            url = "${format.string("url")}&cpn=$cpn",
            mimeType = mimeType,
            codec = codec,
            bitrate = (format.long("bitrate")?.toInt() ?: 0).coerceAtLeast(1),
            initRange = initRange,
            indexRange = indexRange,
            width = format.long("width")?.toInt() ?: 0,
            height = format.long("height")?.toInt() ?: 0,
            fps = format.long("fps")?.toInt() ?: 0,
            hdr = DashManifest.isHdr(codec),
            // "en-US.4": the language and a number.
            language = audioTrack?.substringBefore('.'),
            label = format.string("audioTrack.displayName"),
            role = role(format.string("xtags")),
        )
    }

    private fun range(format: JsonElement, name: String): IntRange? {
        val from = format.long("$name.start")?.toInt() ?: return null
        val to = format.long("$name.end")?.toInt() ?: return null
        return (from..to).takeIf { to > from }
    }

    /** "main" makes ExoPlayer start with the original language instead of a machine dub. */
    private fun role(xtags: String?): String? = when (YoutubeParsingHelper.extractAudioTrackType(xtags)) {
        AudioTrackType.ORIGINAL -> "main"
        AudioTrackType.DUBBED -> "dub"
        AudioTrackType.DESCRIPTIVE -> "description"
        AudioTrackType.SECONDARY -> "alternate"
        null -> null
    }

    private fun subtitle(track: JsonElement): DashSubtitle? {
        val language = track.string("languageCode") ?: return null
        val url = track.string("baseUrl") ?: return null
        val locale = Locale.forLanguageTag(language)
        val auto = track.string("vssId").orEmpty().startsWith("a.")
        return DashSubtitle(
            url = url.replace(OLD_FORMAT, "") + "&fmt=ttml",
            mimeType = "application/ttml+xml",
            language = language,
            label = locale.getDisplayName(locale) + if (auto) " (auto)" else "",
        )
    }

    private companion object {
        /** Every video has them, but they would only be one more line in the quality menu. */
        val BETWEEN_480P_AND_720P = setOf("779", "780", "787", "788")
        val MIME_TYPE = Regex("""^((?:video|audio)/\w+); codecs="([^"]+)"""")
        val OLD_FORMAT = Regex("&(?:fmt|tlang)=[^&]*")
    }
}
