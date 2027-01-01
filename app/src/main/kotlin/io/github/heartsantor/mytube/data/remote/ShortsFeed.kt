package io.github.heartsantor.mytube.data.remote

import io.github.heartsantor.mytube.model.Video
import kotlinx.serialization.json.JsonElement

/** The endless list of Shorts. Most entries are only an id and a picture, so the title can be empty. */
internal class ShortsFeed(answer: JsonElement, now: Long = System.currentTimeMillis()) {
    val videos: List<Video> = answer.list("entries").mapNotNull { short(it.at("command.reelWatchEndpoint"), now) }
    val next: String? = answer.string("continuationEndpoint.continuationCommand.token")

    private fun short(entry: JsonElement?, now: Long): Video? {
        // Sent along for the first ones, so that they can start at once.
        val details = entry.at("unserializedPrefetchData.playerResponse.videoDetails")
        val overlay = entry.at("unserializedPrefetchData.reelItemWatchResponse.overlay")
        val age = overlay.find("timestampText").text()
        return Video(
            id = entry.string("videoId") ?: return null,
            title = details.string("title").orEmpty(),
            channelId = details.string("channelId").orEmpty(),
            channelName = details.string("author").orEmpty(),
            channelAvatar = overlay.find("decoratedAvatarViewModel").find("sources").image(),
            thumbnail = entry.image("thumbnail.thumbnails"),
            durationSec = details.long("lengthSeconds") ?: 0,
            views = details.long("viewCount") ?: -1,
            publishedText = age,
            publishedAt = YouTubeText.date(age, now),
            isShort = true,
        )
    }

    companion object {
        /** Asks for Shorts that fit to this one. */
        fun start(seedVideoId: String): String = Proto.encode {
            text(1, seedVideoId)
            number(5, 3)
        }
    }
}
