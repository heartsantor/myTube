package io.github.heartsantor.mytube.data.remote

import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.Comment
import io.github.heartsantor.mytube.model.MediaItemRef
import io.github.heartsantor.mytube.model.RemotePlaylist
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.YouTubeIds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.ListExtractor.InfoItemsPage
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.comments.CommentsInfo
import org.schabi.newpipe.extractor.comments.CommentsInfoItem
import org.schabi.newpipe.extractor.feed.FeedInfo
import org.schabi.newpipe.extractor.kiosk.KioskInfo
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.Description
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** One page of a list. [next] loads the following page and is null on the last one. */
class ResultPage<T>(val items: List<T>, val next: (suspend () -> ResultPage<T>)?)

enum class SearchFilter(val id: String) {
    ALL("all"), VIDEOS("videos"), CHANNELS("channels"), PLAYLISTS("playlists")
}

/**
 * Rows of the home screen. YouTube no longer has one trending page, and its music and movie charts
 * are closed to other apps, so those rows are searches. That also works in every country.
 */
enum class HomeFeed(internal val kioskId: String? = null, internal val query: String? = null) {
    MUSIC(query = "official music video"),
    GAMING(kioskId = "trending_gaming"),
    NEWS(query = "news today"),
    TRAILERS(query = "official trailer"),
    LIVE(kioskId = "live"),
}

enum class ChannelTab(val id: String) {
    VIDEOS(ChannelTabs.VIDEOS),
    SHORTS(ChannelTabs.SHORTS),
    LIVE(ChannelTabs.LIVESTREAMS),
    PLAYLISTS(ChannelTabs.PLAYLISTS),
}

class ChannelDetails(
    val channel: Channel,
    val banner: String?,
    val description: String,
    internal val tabHandlers: Map<ChannelTab, ListLinkHandler>,
) {
    val tabs get() = tabHandlers.keys.toList()
}

class PlaylistDetails(val playlist: RemotePlaylist, val videos: ResultPage<Video>)

class CommentPage(val comments: ResultPage<CommentThread>, val disabled: Boolean, val isLiveChat: Boolean)

class CommentThread(val comment: Comment, val replies: (suspend () -> ResultPage<CommentThread>)?)

/** All reading from YouTube goes through here. Nothing is ever sent to an account. */
class YouTubeRepository(client: OkHttpClient) {
    private val service = ServiceList.YouTube

    init {
        NewPipe.init(HttpDownloader(client))
    }

    fun applyLocale(settings: Settings, device: Locale) {
        val language = settings.contentLanguage ?: device.language.ifEmpty { "en" }
        val country = settings.contentCountry ?: device.country.ifEmpty { "US" }
        NewPipe.setupLocalization(Localization(language, country), ContentCountry(country))
    }

    suspend fun stream(videoId: String): StreamInfo = io {
        StreamInfo.getInfo(service, YouTubeIds.videoUrl(videoId))
    }

    suspend fun suggestions(query: String): List<String> = io {
        if (query.isBlank()) emptyList() else service.suggestionExtractor.suggestionList(query)
    }

    suspend fun search(query: String, filter: SearchFilter): ResultPage<MediaItemRef> = io {
        val handler = service.searchQHFactory.fromQuery(query, listOf(filter.id), "")
        val info = SearchInfo.getInfo(service, handler)
        page(info.relatedItems, info.nextPage, ::toRef) { SearchInfo.getMoreItems(service, handler, it) }
    }

    suspend fun homeFeed(feed: HomeFeed): ResultPage<Video> = io {
        if (feed.query != null) return@io videoSearch(feed.query)
        val extractor = service.kioskList.getExtractorById(feed.kioskId, null)
        extractor.fetchPage()
        val info = KioskInfo.getInfo(extractor)
        page(info.relatedItems, info.nextPage, ::toVideo) { KioskInfo.getMoreItems(service, info.url, it) }
    }

    private fun videoSearch(query: String): ResultPage<Video> {
        val handler = service.searchQHFactory.fromQuery(query, listOf(SearchFilter.VIDEOS.id), "")
        val info = SearchInfo.getInfo(service, handler)
        return page(info.relatedItems, info.nextPage, { toRef(it) as? Video }) { SearchInfo.getMoreItems(service, handler, it) }
    }

    suspend fun channel(channelId: String): ChannelDetails = io {
        val info = ChannelInfo.getInfo(service, YouTubeIds.channelUrl(channelId))
        val handlers = ChannelTab.entries.mapNotNull { tab ->
            info.tabs.find { it.contentFilters.firstOrNull() == tab.id }?.let { tab to it }
        }.toMap()
        ChannelDetails(
            channel = Channel(
                id = YouTubeIds.channelIdFromUrl(info.url).takeIf { it.startsWith("UC") } ?: info.id.removePrefix("channel/"),
                name = info.name,
                avatar = info.avatars.best(),
                subscribers = info.subscriberCount,
                verified = info.isVerified,
            ),
            banner = info.banners.best(),
            description = info.description.orEmpty(),
            tabHandlers = handlers,
        )
    }

    suspend fun channelTab(details: ChannelDetails, tab: ChannelTab): ResultPage<MediaItemRef> = io {
        val handler = details.tabHandlers[tab] ?: return@io ResultPage(emptyList(), null)
        val info = ChannelTabInfo.getInfo(service, handler)
        page(info.relatedItems, info.nextPage, { toRef(it)?.withChannel(details.channel) }) {
            ChannelTabInfo.getMoreItems(service, handler, it)
        }
    }

    /** Newest uploads of one channel: the videos tab, or the smaller RSS feed when that fails. */
    suspend fun latestUploads(channel: Channel): List<Video> = io {
        val fromTab = runCatching {
            val extractor = service.getChannelTabExtractorFromId("channel/${channel.id}", ChannelTabs.VIDEOS)
            extractor.fetchPage()
            extractor.initialPage.items
        }.getOrElse { FeedInfo.getInfo(service, YouTubeIds.channelUrl(channel.id)).relatedItems }
        fromTab.mapNotNull { (toRef(it)?.withChannel(channel)) as? Video }
    }

    suspend fun playlist(playlistId: String): PlaylistDetails = io {
        val url = YouTubeIds.playlistUrl(playlistId)
        val info = PlaylistInfo.getInfo(service, url)
        PlaylistDetails(
            playlist = RemotePlaylist(
                id = playlistId,
                title = info.name,
                thumbnail = info.thumbnails.best(),
                channelName = info.uploaderName.orEmpty(),
                videoCount = info.streamCount,
            ),
            videos = page(info.relatedItems, info.nextPage, ::toVideo) { PlaylistInfo.getMoreItems(service, url, it) },
        )
    }

    /** With [liveChat], the token of a running stream's chat, the newest chat messages instead. */
    suspend fun comments(videoId: String, liveChat: String? = null): CommentPage = io {
        val extractor = service.getCommentsExtractor(YouTubeIds.videoUrl(videoId))
        if (liveChat != null) extractor.setLiveChatContinuation(liveChat)
        val info = CommentsInfo.getInfo(extractor)
        CommentPage(
            comments = page(info.relatedItems, info.nextPage, { toThread(info, it) }) {
                CommentsInfo.getMoreItems(info, it)
            },
            disabled = info.isCommentsDisabled && !info.isLiveChat,
            isLiveChat = info.isLiveChat,
        )
    }

    private fun toThread(info: CommentsInfo, item: CommentsInfoItem): CommentThread {
        val replies = item.replies
        return CommentThread(
            comment = Comment(
                id = item.commentId.orEmpty(),
                author = item.uploaderName.orEmpty(),
                authorAvatar = item.uploaderAvatars.best(),
                textHtml = item.commentText.asHtml(),
                publishedText = item.textualUploadDate,
                likes = item.textualLikeCount?.takeIf { it.isNotBlank() && it != "0" },
                replyCount = item.replyCount.coerceAtLeast(0),
                pinned = item.isPinned,
                hearted = item.isHeartedByUploader,
                byUploader = item.isChannelOwner,
            ),
            replies = replies?.let {
                { io { nextPage(it, { reply -> toThread(info, reply) }) { p -> CommentsInfo.getMoreItems(info, p) } } }
            },
        )
    }

    private fun <I : InfoItem, T> page(
        items: List<I>,
        next: Page?,
        map: (I) -> T?,
        more: (Page) -> InfoItemsPage<I>,
    ): ResultPage<T> = ResultPage(
        items = items.mapNotNull(map),
        next = next?.takeIf(Page::isValid)?.let { { io { nextPage(it, map, more) } } },
    )

    private fun <I : InfoItem, T> nextPage(page: Page, map: (I) -> T?, more: (Page) -> InfoItemsPage<I>): ResultPage<T> {
        val result = more(page)
        return page(result.items, result.nextPage, map, more)
    }

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

    companion object {
        fun toRef(item: InfoItem): MediaItemRef? = when (item) {
            is StreamInfoItem -> toVideo(item)
            is ChannelInfoItem -> Channel(
                id = YouTubeIds.channelIdFromUrl(item.url),
                name = item.name,
                avatar = item.thumbnails.best(),
                subscribers = item.subscriberCount,
                verified = item.isVerified,
            )
            is PlaylistInfoItem -> RemotePlaylist(
                id = YouTubeIds.playlistIdFromUrl(item.url),
                title = item.name,
                thumbnail = item.thumbnails.best(),
                channelName = item.uploaderName.orEmpty(),
                videoCount = item.streamCount,
            )
            else -> null
        }

        fun toVideo(item: StreamInfoItem) = Video(
            id = YouTubeIds.videoIdFromUrl(item.url),
            title = item.name,
            channelId = YouTubeIds.channelIdFromUrl(item.uploaderUrl),
            channelName = item.uploaderName.orEmpty(),
            channelAvatar = item.uploaderAvatars.best(),
            thumbnail = item.thumbnails.best(),
            durationSec = item.duration.coerceAtLeast(0),
            views = item.viewCount,
            publishedText = item.textualUploadDate,
            publishedAt = item.uploadDate?.instant?.toEpochMilli(),
            isLive = item.streamType == StreamType.LIVE_STREAM || item.streamType == StreamType.AUDIO_LIVE_STREAM,
            isShort = item.isShortFormContent,
        )

        fun toVideo(info: StreamInfo) = Video(
            id = info.id,
            title = info.name,
            channelId = YouTubeIds.channelIdFromUrl(info.uploaderUrl),
            channelName = info.uploaderName.orEmpty(),
            channelAvatar = info.uploaderAvatars.best(),
            thumbnail = info.thumbnails.best(),
            durationSec = info.duration.coerceAtLeast(0),
            views = info.viewCount,
            // The player page only has a technical timestamp, unlike the "3 days ago" in lists.
            publishedText = info.uploadDate?.getLocalDateTime(ZoneId.systemDefault())
                ?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)),
            publishedAt = info.uploadDate?.instant?.toEpochMilli(),
            isLive = info.streamType == StreamType.LIVE_STREAM || info.streamType == StreamType.AUDIO_LIVE_STREAM,
            isShort = info.isShortFormContent,
        )

        /** Items in a channel's own tabs leave out whose they are. */
        private fun MediaItemRef.withChannel(channel: Channel): MediaItemRef = when (this) {
            is Video -> copy(
                channelId = channelId.ifEmpty { channel.id },
                channelName = channelName.ifEmpty { channel.name },
                channelAvatar = channelAvatar ?: channel.avatar,
            )
            is RemotePlaylist -> copy(channelName = channelName.ifEmpty { channel.name })
            is Channel -> this
        }

        fun Description.asHtml(): String = when (type) {
            Description.Type.HTML -> content
            else -> content.replace("&", "&amp;").replace("<", "&lt;").replace("\n", "<br>")
        }

        /** Sharp enough for a TV card without downloading the full-size image. */
        fun List<Image>.best(maxWidth: Int = 720): String? =
            (filter { it.width in 1..maxWidth }.maxByOrNull { it.width } ?: minByOrNull { it.width } ?: firstOrNull())?.url
    }
}
