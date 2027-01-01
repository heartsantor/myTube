package io.github.heartsantor.mytube.data.remote

import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.Video
import org.w3c.dom.Element
import java.time.OffsetDateTime
import javax.xml.parsers.DocumentBuilderFactory

/**
 * The RSS feeds of a channel: its 15 newest uploads with exact dates and views, but without
 * durations. They are about 20 times smaller than the list on the channel's page.
 */
internal object UploadsFeed {
    private const val ADDRESS = "https://www.youtube.com/feeds/videos.xml"

    /** Videos, Shorts and streams together. */
    fun url(channelId: String) = "$ADDRESS?channel_id=$channelId"

    /** Only streams: running, planned and past ones. */
    fun streamsUrl(channelId: String) = "$ADDRESS?playlist_id=UULV${channelId.removePrefix("UC")}"

    fun parse(xml: String, channel: Channel): List<Video> {
        val feed = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml.byteInputStream())
        val entries = feed.getElementsByTagName("entry")
        return (0 until entries.length).mapNotNull { entry(entries.item(it) as Element, channel) }
    }

    private fun entry(entry: Element, channel: Channel): Video? = Video(
        id = entry.first("yt:videoId")?.textContent ?: return null,
        title = entry.first("title")?.textContent.orEmpty(),
        channelId = channel.id,
        channelName = channel.name,
        channelAvatar = channel.avatar,
        thumbnail = entry.first("media:thumbnail")?.getAttribute("url"),
        views = entry.first("media:statistics")?.getAttribute("views")?.toLongOrNull() ?: -1,
        publishedAt = entry.first("published")?.let { OffsetDateTime.parse(it.textContent).toInstant().toEpochMilli() },
        isShort = "/shorts/" in entry.first("link")?.getAttribute("href").orEmpty(),
    )

    private fun Element.first(tag: String) = getElementsByTagName(tag).item(0) as Element?
}
