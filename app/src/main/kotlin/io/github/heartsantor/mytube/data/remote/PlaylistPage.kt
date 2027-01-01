package io.github.heartsantor.mytube.data.remote

import io.github.heartsantor.mytube.model.RemotePlaylist
import io.github.heartsantor.mytube.model.Video
import kotlinx.serialization.json.JsonElement
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException

class PlaylistDetails(
    val playlist: RemotePlaylist,
    val videos: ResultPage<Video>,
    /** Empty for lists made by YouTube itself. */
    val channelId: String = "",
    val description: String = "",
    val updatedAt: Long? = null,
)

/** The page of a playlist. Its facts are in two places, of which not every list has both. */
internal class PlaylistPage(answer: JsonElement, id: String, now: Long = System.currentTimeMillis()) {
    private val sidebar = answer.list("sidebar.playlistSidebarRenderer.items")
    private val facts = sidebar.firstNotNullOfOrNull { it.at("playlistSidebarPrimaryInfoRenderer") }
    private val header = answer.at("header.playlistHeaderRenderer")
    private val summary = answer.at("microformat.microformatDataRenderer")
    private val owner = sidebar.firstNotNullOfOrNull { it.at("playlistSidebarSecondaryInfoRenderer.videoOwner.videoOwnerRenderer.title") }
        ?: header.at("ownerText")
    private val stats = (facts.list("stats") + header.list("stats")).mapNotNull { it.text() }

    val page = InnerTubeItems.page(answer, now)
    val playlist = RemotePlaylist(
        id = id,
        title = facts.text("title") ?: header.text("title") ?: summary.string("title") ?: throw ContentNotAvailableException(
            answer.list("alerts").firstNotNullOfOrNull { it.text("alertRenderer.text") } ?: "No such playlist",
        ),
        thumbnail = summary.image("thumbnail.thumbnails")
            ?: facts.image("thumbnailRenderer.playlistVideoThumbnailRenderer.thumbnail.thumbnails")
            ?: page.items.filterIsInstance<Video>().firstOrNull()?.thumbnail,
        channelName = owner.text().orEmpty(),
        videoCount = YouTubeText.count(stats.find { it.endsWith(" video") || it.endsWith(" videos") }),
    )
    val channelId = owner.string("runs.0.navigationEndpoint.browseEndpoint.browseId").orEmpty()
    val description = facts.text("description") ?: header.text("descriptionText") ?: summary.string("description").orEmpty()
    val updatedAt = stats.firstNotNullOfOrNull { YouTubeText.date(it, now) }
}

/**
 * A list as it stands beside one of its videos while that plays. Of a playlist this is the part around the video,
 * about a hundred. A mix is put together around its video and has no other page.
 */
internal class MixPage(answer: JsonElement, id: String, now: Long = System.currentTimeMillis()) {
    private val mix = answer.at("contents.twoColumnWatchNextResults.playlist.playlist")
        ?: throw ContentNotAvailableException("No such mix")
    private val entries = mix.list("contents").mapNotNull { it.at("playlistPanelVideoRenderer") }

    /** A later page repeats what came before the video it was asked for. */
    private val current = (mix.long("localCurrentIndex") ?: mix.long("currentIndex"))?.toInt() ?: 0
    val videos = entries.mapNotNull { InnerTubeItems.video(it, now) }
    val newVideos = entries.drop(current + 1).mapNotNull { InnerTubeItems.video(it, now) }

    /** What to ask for to get the following page: the last video with its place in the list. */
    val last: JsonElement? = entries.lastOrNull().at("navigationEndpoint.watchEndpoint").takeIf { newVideos.isNotEmpty() }

    val playlist = RemotePlaylist(
        id = id,
        title = mix.text("title").orEmpty(),
        thumbnail = videos.firstOrNull()?.thumbnail,
        channelName = mix.text("ownerName").orEmpty(),
    )

    companion object {
        /** Lists of YouTube Music start with the same two letters, but have a page of their own. */
        fun isMix(playlistId: String) = playlistId.startsWith("RD") && !playlistId.startsWith("RDCLAK")

        /** The mix that YouTube makes for a video. */
        fun of(videoId: String) = "RD$videoId"

        /** The video a mix was made for, null for mixes around an artist. */
        fun videoId(playlistId: String): String? = VIDEO_MIX.matchEntire(playlistId)?.groupValues?.get(1)

        private val VIDEO_MIX = Regex("RD(?:MM|AMVM)?([A-Za-z0-9_-]{11})")
    }
}
