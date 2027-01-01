package io.github.heartsantor.mytube.data.backup

import io.github.heartsantor.mytube.data.local.SubscriptionEntity
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.YouTubeIds
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.time.Instant

/** Files with subscriptions that other apps can read. */
enum class ChannelFormat(val extension: String, val mimeType: String) {
    NEWPIPE("json", "application/json") {
        override fun write(channels: List<SubscriptionEntity>) = buildJsonObject {
            put("app_version", "")
            put("app_version_int", 0)
            putJsonArray("subscriptions") {
                channels.forEach { channel ->
                    addJsonObject {
                        put("service_id", 0)
                        put("url", YouTubeIds.channelUrl(channel.channelId))
                        put("name", channel.name)
                    }
                }
            }
        }.toString()
    },
    OPML("opml", "text/x-opml") {
        override fun write(channels: List<SubscriptionEntity>) = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<opml version=\"1.1\">\n<body>\n")
            channels.forEach {
                val name = it.name.escapeXml()
                append("<outline text=\"$name\" title=\"$name\" type=\"rss\" ")
                append("xmlUrl=\"https://www.youtube.com/feeds/videos.xml?channel_id=${it.channelId.escapeXml()}\"/>\n")
            }
            append("</body>\n</opml>\n")
        }
    },
    ;

    abstract fun write(channels: List<SubscriptionEntity>): String
}

data class ListedVideo(val video: Video, val addedAt: Long)

/** Files with the videos of one playlist. */
enum class VideoFormat(val extension: String, val mimeType: String) {
    TEXT("txt", "text/plain") {
        override fun write(name: String, videos: List<ListedVideo>) =
            videos.joinToString("\n\n", prefix = "$name\n\n", postfix = "\n") { "${it.video.title}\n${it.video.url}" }
    },

    /** The first columns are those of Google Takeout, so that other apps can read the file too. */
    CSV("csv", "text/csv") {
        override fun write(name: String, videos: List<ListedVideo>) = buildString {
            append(csvRow("Video ID", "Playlist Video Creation Timestamp", "Title", "Channel", "Channel ID", "Link"))
            videos.forEach { (video, addedAt) ->
                append(csvRow(video.id, Instant.ofEpochMilli(addedAt).toString(), video.title, video.channelName, video.channelId, video.url))
            }
        }
    },
    ;

    abstract fun write(name: String, videos: List<ListedVideo>): String
}

private fun String.escapeXml() =
    replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
