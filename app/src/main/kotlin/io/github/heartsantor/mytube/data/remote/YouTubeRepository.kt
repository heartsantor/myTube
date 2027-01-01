package io.github.heartsantor.mytube.data.remote

import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.MediaItemRef
import io.github.heartsantor.mytube.model.Post
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.YouTubeIds
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Request as ExtractorRequest
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.stream.Description
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType

/** One page of a list. [next] loads the following page and is null on the last one. */
class ResultPage<T>(val items: List<T>, val next: (suspend () -> ResultPage<T>)?) {

    /** Changes the items of this page and of all that follow. */
    internal fun <R> map(change: (List<T>) -> List<R>): ResultPage<R> =
        ResultPage(change(items), next?.let { more -> { more().map(change) } })

    /** Goes on with [other] when this list is over. */
    internal fun then(other: suspend () -> ResultPage<T>): ResultPage<T> =
        ResultPage(items, next?.let { more -> { more().then(other) } } ?: other)
}

/** The videos on the page of a channel, and its [picture]. */
class UploadsPage(val picture: String?, val videos: List<Video>)

enum class SearchFilter(internal val type: SearchType?) {
    ALL(null), VIDEOS(SearchType.VIDEOS), CHANNELS(SearchType.CHANNELS), PLAYLISTS(SearchType.PLAYLISTS)
}

/**
 * All reading from YouTube goes through here. Nothing is ever sent to an account.
 *
 * The streams come from NewPipeExtractor. Lists are requested by the app itself, because the
 * library leaves out much of what is in them, such as Shorts, filters and the order of a channel.
 */
class YouTubeRepository(client: OkHttpClient) {
    private val service = ServiceList.YouTube
    private val gate = RequestGate()
    private val downloader = HttpDownloader(client, onRefused = gate::rest)
    private val innerTube = InnerTube(downloader)
    private val watched = WatchCache()
    private val pagesInsteadOfFeeds = HourlyLimit(10)
    private val uploadsPages = HourlyLimit(20)

    init {
        NewPipe.init(downloader)
    }

    fun apply(settings: Settings, device: Locale) {
        downloader.restricted = settings.restrictedMode
        val language = device.language.ifEmpty { "en" }
        val country = settings.contentCountry ?: device.country.ifEmpty { "US" }
        NewPipe.setupLocalization(Localization(language, country), ContentCountry(country))
    }

    // Watching

    /**
     * Loads everything about a video.
     *
     * [onStreams] gets the addresses to play about a second earlier than the rest, on a background
     * thread. It is not called when only the finished page can tell how to play the video, or when
     * the caller was cancelled before they arrived.
     */
    suspend fun watch(videoId: String, onStreams: (PlayerStreams) -> Unit = {}): WatchPage = io {
        var streams: PlayerStreams? = null
        var nextAnswer: String? = null
        val job = currentCoroutineContext().job
        var planned: Video? = null
        val info = try {
            extract(videoId) { request, body ->
                // The library does not notice when somebody has already gone on to another video.
                job.ensureActive()
                if (isPlayerAnswer(request, videoId)) {
                    val response = attempt { playerResponse(request, body, videoId) }
                    streams = attempt { response?.streams() }?.also(onStreams)
                    planned = attempt { response?.planned() }
                } else if ("/v1/next" in request.url()) {
                    nextAnswer = body
                }
            }
        } catch (e: ContentNotAvailableException) {
            throw planned?.let { NotStartedException(it, e) } ?: e
        }
        val extras = nextAnswer?.let { attempt { WatchExtras.parse(Json.parseToJsonElement(it)) } } ?: WatchExtras()
        WatchPage(info, extras, streams).also { watched.put(videoId, it) }
    }

    /** A page loaded a short while ago, as long as its addresses still work. */
    fun cachedWatch(videoId: String): WatchPage? = watched.page(videoId)

    private fun extract(videoId: String, onAnswer: (ExtractorRequest, String) -> Unit): StreamInfo = try {
        downloader.listening(onAnswer) { StreamInfo.getInfo(service, YouTubeIds.videoUrl(videoId)) }
    } catch (e: SignInConfirmNotBotException) {
        gate.rest()
        throw e
    }

    /** Only the request for the streams names the video in its address. The one for the dates does not. */
    private fun isPlayerAnswer(request: ExtractorRequest, videoId: String): Boolean {
        val url = request.url().toHttpUrl()
        return url.encodedPath.endsWith("/player") && url.queryParameter("id") == videoId
    }

    private fun playerResponse(request: ExtractorRequest, body: String, videoId: String): PlayerResponse {
        val sent = request.dataToSend()?.decodeToString().orEmpty()
        return PlayerResponse(body, videoId, Json.parseToJsonElement(sent).string("cpn"))
    }

    /** Continues [WatchExtras.related]. */
    suspend fun moreRelated(token: String): ResultPage<MediaItemRef> = more("next", token)

    /** People watching a live stream right now, null when it is not running. */
    suspend fun liveViewers(videoId: String): Long? = io {
        viewCount(videoId).takeIf { WATCHING in it }?.let(YouTubeText::count)?.takeIf { it >= 0 }
    }

    /** For example "9,172 watching now", "317 waiting" before a stream starts, or "1,000 views". */
    private fun viewCount(videoId: String): String =
        innerTube.post("updated_metadata") { put("videoId", videoId) }.find("videoViewCountRenderer").text("viewCount").orEmpty()

    /** The small answer for pages that embed a video, with its title and the name of its channel. */
    suspend fun embedding(videoId: String): Response = gate.later {
        downloader.get(
            "https://www.youtube.com/oembed?format=json".toHttpUrl().newBuilder()
                .addQueryParameter("url", YouTubeIds.videoUrl(videoId)).build().toString(),
        )
    }

    /** All subtitles of a video. A language can be there twice, written by people and automatic. */
    suspend fun captions(videoId: String): List<Caption> = io {
        (cachedWatch(videoId) ?: watch(videoId)).info.subtitles.filter { it.isUrl }
            .map { Caption(it.content, it.displayLanguageName, it.languageTag, it.isAutoGenerated) }
            .distinctBy { it.language to it.automatic }
    }

    /**
     * The subtitles of a video in another language, or null while YouTube does not want to translate.
     *
     * @param from the language to translate from, if there is a choice
     */
    suspend fun translatedCaptions(videoId: String, language: String, from: String?): List<TranscriptCue>? {
        val caption = bestCaption(captions(videoId), listOfNotNull(from)) ?: return null
        return (transcript(caption.url, language) as? TranscriptResult.Cues)?.cues?.ifEmpty { null }
    }

    /** The spoken text from the address of a subtitle track, in [translateTo] if given, for example "bn". */
    suspend fun transcript(subtitleUrl: String, translateTo: String? = null): TranscriptResult = io {
        try {
            val response = downloader.get(Transcript.url(subtitleUrl, translateTo))
            // An address that has expired gives an error page or nothing at all.
            if (response.responseCode() != 200 || !response.responseBody().startsWith("{")) TranscriptResult.NotAvailableNow
            else TranscriptResult.Cues(Transcript.parse(response.responseBody()))
        } catch (_: ReCaptchaException) {
            TranscriptResult.NotAvailableNow
        }
    }

    // Discovery

    suspend fun topic(topic: Topic): ResultPage<MediaItemRef> = io {
        val answer = topic.browseId?.let { attempt { innerTube.browse(it, topic.params) } }
        val page = answer?.let { InnerTubeItems.page(it) }
        val rows = answer?.let { InnerTubeItems.shelves(it) }.orEmpty().ifEmpty { listOfNotNull(page?.items) }
            .map { row -> row.filter { it is Video && !it.isShort } }
            .filter { it.isNotEmpty() }
        val fromSearch: suspend () -> ResultPage<MediaItemRef> = { search(topic.query, topic.options).asPage() }
        when {
            rows.isEmpty() -> fromSearch()
            // The chart is the same in every country, the search is not.
            topic == Topic.MUSIC -> fromSearch().let { ResultPage(mixed(listOf(it.items) + rows), it.next) }
            else -> ResultPage(mixed(rows), page?.next?.let { { more("browse", it) } } ?: fromSearch)
        }
    }

    /** Only what came out in the last days. The page of a topic cannot be limited like that, a search can. */
    suspend fun newOn(topic: Topic): ResultPage<MediaItemRef> =
        search(topic.query, topic.options.copy(date = SearchDate.THIS_WEEK)).asPage()

    /** A topic in somebody's own words: what came out lately, and after that everything else. */
    suspend fun topic(words: String): ResultPage<MediaItemRef> {
        val options = SearchOptions(SearchType.VIDEOS)
        val all: suspend () -> ResultPage<MediaItemRef> = { search(words, options).asPage() }
        val new = search(words, options.copy(date = SearchDate.THIS_MONTH)).asPage()
        return if (new.items.isEmpty()) all() else new.then(all)
    }

    suspend fun suggestions(query: String): List<String> = io {
        if (query.isBlank()) emptyList() else service.suggestionExtractor.suggestionList(query)
    }

    suspend fun search(query: String, filter: SearchFilter): ResultPage<MediaItemRef> =
        search(query, SearchOptions(filter.type)).asPage()

    suspend fun search(query: String, options: SearchOptions): SearchResult = io {
        searchPage(options) {
            innerTube.post("search") {
                put("query", query)
                options.encode()?.let { put("params", it) }
            }
        }
    }

    private fun searchPage(options: SearchOptions, load: () -> JsonElement): SearchResult {
        val page = SearchPage(load(), options)
        val next = page.next?.let { token -> suspend { io { searchPage(options) { innerTube.more("search", token) } } } }
        return SearchResult(page.items, page.shorts, page.suggestion, page.corrected, next, page.ofChannel)
    }

    private fun SearchResult.asPage(): ResultPage<MediaItemRef> =
        ResultPage(items, next?.let { more -> { more().asPage() } })

    // Shorts

    /** Endless Shorts that fit to one. Titles and channels are mostly empty until [watch] has loaded them. */
    suspend fun shortsFeed(seedVideoId: String): ResultPage<Video> = io {
        shortsPage { put("sequenceParams", ShortsFeed.start(seedVideoId)) }
    }

    private fun shortsPage(fields: JsonObjectBuilder.() -> Unit): ResultPage<Video> {
        val feed = ShortsFeed(innerTube.post("reel/reel_watch_sequence", fields))
        return ResultPage(feed.videos, feed.next?.let { token -> { io { shortsPage { put("continuation", token) } } } })
    }

    suspend fun channelShorts(channel: Channel): ResultPage<Video> = io {
        val page = InnerTubeItems.page(innerTube.browse(channel.id, CHANNEL_SHORTS))
        channelItems(page, channel).map { items -> items.filterIsInstance<Video>().filter { it.isShort } }
    }

    /** Shorts that are popular in the chosen country, to begin with when there is no history. */
    suspend fun firstShorts(): ResultPage<Video> =
        search("shorts", SearchOptions(SearchType.SHORTS, SearchDate.THIS_WEEK)).asPage()
            .map { it.filterIsInstance<Video>() }

    // Channels

    /**
     * Brings the newest videos along, or with [home] the rows of the first page, which is four times the data.
     *
     * @param channelId can also be the end of an address, such as "@name"
     */
    suspend fun channel(channelId: String, home: Boolean = false): ChannelDetails = io {
        ChannelPage.parse(innerTube.browse(canonicalId(channelId), if (home) CHANNEL_HOME else CHANNEL_VIDEOS))
    }

    suspend fun channelHome(details: ChannelDetails): List<ChannelShelf> =
        details.shelves ?: channel(details.channel.id, home = true).shelves.orEmpty()

    private fun canonicalId(channelId: String): String {
        if (channelId.startsWith("UC")) return channelId
        return targetOf(YouTubeIds.channelUrl(channelId)).string("browseEndpoint.browseId")
            ?: throw ContentNotAvailableException("No such channel")
    }

    private fun targetOf(url: String): JsonElement? =
        innerTube.post("navigation/resolve_url") { put("url", url) }.at("endpoint")

    /** Where an address leads that only YouTube understands. Throws when the app has no page for it. */
    suspend fun resolve(url: String): YouTubeIds.Link = io {
        val target = targetOf(url)
        val channel = target.string("browseEndpoint.browseId")?.takeIf { it.startsWith("UC") }
        target.string("watchEndpoint.videoId")?.let { YouTubeIds.Link.Video(it) }
            ?: channel?.let { YouTubeIds.Link.Channel(it) }
            ?: throw ContentNotAvailableException("No page for $url")
    }

    /** The latest items again when a small channel does not offer [order]. */
    suspend fun channelTab(
        details: ChannelDetails,
        tab: ChannelTab,
        order: ChannelOrder = ChannelOrder.LATEST,
    ): ResultPage<MediaItemRef> = io {
        val params = details.tabParams[tab] ?: return@io ResultPage(emptyList(), null)
        val first = details.pages.getOrPut(tab) { ChannelTabPage(innerTube.browse(details.channel.id, params)) }
        val ordered = first.orders[order]?.takeIf { order != ChannelOrder.LATEST }
        channelItems(ordered?.let { InnerTubeItems.page(innerTube.more("browse", it)) } ?: first.page, details.channel)
    }

    suspend fun channelSearch(channel: Channel, query: String): ResultPage<MediaItemRef> = io {
        channelItems(InnerTubeItems.page(innerTube.browse(channel.id, CHANNEL_SEARCH, query)), channel)
    }

    private fun channelItems(page: ItemPage, channel: Channel): ResultPage<MediaItemRef> =
        pageOf("browse", page).map { items -> items.map { it.ownedBy(channel) } }

    suspend fun channelPosts(channel: Channel): ResultPage<Post> = io {
        postPage(innerTube.browse(channel.id, CHANNEL_POSTS), channel)
    }

    /** @param channelId whose post it is. Without it one more request has to find that out. */
    suspend fun post(id: String, channelId: String? = null): PostDetails = io {
        val params = if (channelId != null) Posts.params(id, channelId)
        else targetOf(YouTubeIds.postUrl(id)).string("browseEndpoint.params") ?: throw ContentNotAvailableException("No such post")
        val answer = innerTube.browse("FEpost_detail", params)
        val post = Posts.parse(answer, Channel(channelId.orEmpty(), "")).firstOrNull() ?: throw ContentNotAvailableException("No such post")
        val comments = answer.find("continuationItemRenderer").find("token").string()
        PostDetails(post, comments?.let(::postComments))
    }

    private fun postPage(answer: JsonElement, channel: Channel): ResultPage<Post> = ResultPage(
        Posts.parse(answer, channel),
        InnerTubeItems.page(answer).next?.let { token -> { io { postPage(innerTube.more("browse", token), channel) } } },
    )

    /** All links, the country and the age of a channel. Null when it does not tell. */
    suspend fun channelAbout(details: ChannelDetails): ChannelAbout? = io {
        details.aboutToken?.let { ChannelPage.about(innerTube.more("browse", it)) }
    }

    /**
     * Newest uploads of one channel. Meant for going through all channels, so it lets everything
     * go first that somebody is waiting for, and fails at once while YouTube wants a break.
     *
     * They come from the small RSS feed: with Shorts and live streams and exact dates, but without
     * durations and planned streams. That is enough to notice something new. When it does not
     * answer, the large page replaces it, but only a few times an hour.
     *
     * @param running ids of streams that were live when they were last looked at
     */
    suspend fun latestUploads(channel: Channel, running: Set<String> = emptySet()): List<Video> = gate.later {
        attempt { uploadsFromFeed(channel, running) } ?: uploadsInsteadOfFeed(channel)
    }

    private fun uploadsInsteadOfFeed(channel: Channel): List<Video> {
        // Sometimes no feed answers for hours. The pages of 200 channels would be 90 MB.
        if (!pagesInsteadOfFeeds.tryStart()) throw BadAnswerException("The feeds do not answer")
        return uploadsFromPage(channel).videos
    }

    /** What the feed leaves out. Null when enough of these large pages have been loaded in the last hour. */
    suspend fun uploadsPage(channel: Channel): UploadsPage? = gate.later {
        if (uploadsPages.tryStart()) uploadsFromPage(channel) else null
    }

    private fun uploadsFromPage(channel: Channel): UploadsPage {
        val details = ChannelPage.parse(innerTube.browse(channel.id, CHANNEL_VIDEOS))
        val videos = details.pages[ChannelTab.VIDEOS]?.page?.items.orEmpty().filterIsInstance<Video>()
        return UploadsPage(details.channel.avatar, videos.map { it.ownedBy(details.channel) })
    }

    /**
     * The feed does not tell streams apart, so new videos, those that nobody has seen and the
     * [running] ones are checked. Most of the time there are none.
     */
    private fun uploadsFromFeed(channel: Channel, running: Set<String>): List<Video> {
        val uploads = feed(UploadsFeed.url(channel.id), channel)
        val yesterday = System.currentTimeMillis() - DAY_MS
        val unclear = uploads.filter { !it.isShort && (it.views == 0L || (it.publishedAt ?: 0) > yesterday || it.id in running) }
        if (unclear.isEmpty()) return uploads
        val streams = attempt { feed(UploadsFeed.streamsUrl(channel.id), channel) }.orEmpty().map { it.id } + running
        val counts = unclear.filter { it.views == 0L || it.id in streams }
            .sortedByDescending { it.id in running }.take(MAX_STREAMS_TO_CHECK)
            .associate { it.id to attempt { viewCount(it.id) } }
        return uploads.mapNotNull { video ->
            val count = counts[video.id]
            when {
                // Running ones have no date, as in all other lists. The feed has the one of the announcement.
                count != null && WATCHING in count -> video.copy(isLive = true, views = YouTubeText.count(count), publishedAt = null)
                // It is only planned. When it starts, it will be new.
                count != null && "waiting" in count -> null
                count != null -> video
                video.id in running -> video.copy(isLive = true, views = -1, publishedAt = null)
                // It may be planned as well. The next check will tell.
                video.views == 0L -> null
                else -> video
            }
        }
    }

    private fun feed(url: String, channel: Channel): List<Video> {
        val response = downloader.get(url)
        if (response.responseCode() != 200) throw BadAnswerException("The feed answered ${response.responseCode()}")
        return UploadsFeed.parse(response.responseBody(), channel)
    }

    // Playlists

    suspend fun playlist(playlistId: String): PlaylistDetails = io {
        if (MixPage.isMix(playlistId)) return@io mix(playlistId)
        val page = PlaylistPage(innerTube.browse("VL$playlistId"), playlistId)
        val owner = Channel(page.channelId, page.playlist.channelName)
        PlaylistDetails(
            playlist = page.playlist,
            // In courses the cards do not name the owner.
            videos = pageOf("browse", page.page).map { items ->
                items.filterIsInstance<Video>().map { if (it.channelId in setOf("", owner.id)) it.ownedBy(owner) else it }
            },
            channelId = page.channelId,
            description = page.description,
            updatedAt = page.updatedAt,
        )
    }

    private fun mix(playlistId: String): PlaylistDetails {
        val page = MixPage(
            innerTube.post("next") {
                put("playlistId", playlistId)
                MixPage.videoId(playlistId)?.let { put("videoId", it) }
            },
            playlistId,
        )
        return PlaylistDetails(page.playlist, ResultPage(page.videos, moreOfMix(page, playlistId)))
    }

    private fun moreOfMix(page: MixPage, playlistId: String): (suspend () -> ResultPage<Video>)? = page.last?.let { last ->
        {
            io {
                val following = MixPage(
                    innerTube.post("next") {
                        put("playlistId", playlistId)
                        put("videoId", last.string("videoId"))
                        put("playlistIndex", last.long("index"))
                        put("params", last.string("params"))
                    },
                    playlistId,
                )
                ResultPage(following.newVideos, moreOfMix(following, playlistId))
            }
        }
    }

    /** The part of a playlist or mix around one of its videos. Costs a single request, wherever in the list the video is. */
    suspend fun listAround(playlistId: String, videoId: String): List<Video> = io { beside(playlistId, videoId).videos }

    /** How a playlist or mix goes on after [videoId], for the background. Empty at its end. */
    suspend fun listAfter(playlistId: String, videoId: String): List<Video> = gate.later { beside(playlistId, videoId).newVideos }

    private fun beside(playlistId: String, videoId: String) = MixPage(
        innerTube.post("next") {
            put("playlistId", playlistId)
            put("videoId", videoId)
            put("params", MIX_GOES_ON)
        },
        playlistId,
    )

    /** As much of a playlist as is needed to play it from start to end, but not more than [max] videos. A mix never ends. */
    suspend fun allVideos(playlistId: String, max: Int = 500): List<Video> {
        val videos = LinkedHashMap<String, Video>()
        val enough = if (MixPage.isMix(playlistId)) minOf(max, MAX_OF_MIX) else max
        var page: ResultPage<Video>? = playlist(playlistId).videos
        while (page != null) {
            val before = videos.size
            page.items.forEach { videos.putIfAbsent(it.id, it) }
            // A mix that only repeats itself would never end.
            if (videos.size >= enough || videos.size == before) break
            page = page.next?.invoke()
        }
        return videos.values.take(enough)
    }

    // Comments and chat

    suspend fun comments(videoId: String, order: CommentOrder = CommentOrder.TOP): CommentPage = io {
        commentPage(Comments(innerTube.more("next", Comments.token(videoId, order))), "next")
    }

    /** The comments under a post. Only their first page tells how to get them in another order. */
    private fun postComments(first: String): suspend (CommentOrder) -> CommentPage {
        var newest: String? = null
        return { order ->
            io {
                val comments = Comments(innerTube.more("browse", newest?.takeIf { order == CommentOrder.NEWEST } ?: first))
                newest = comments.newest ?: newest
                commentPage(comments, "browse")
            }
        }
    }

    private fun commentPage(comments: Comments, endpoint: String) =
        CommentPage(threads(comments, endpoint), comments.disabled, comments.count)

    private fun threads(comments: Comments, endpoint: String): ResultPage<CommentThread> {
        fun load(token: String): suspend () -> ResultPage<CommentThread> =
            { io { threads(Comments(innerTube.more(endpoint, token)), endpoint) } }
        return ResultPage(
            comments.threads.map { CommentThread(it.comment, it.repliesToken?.let(::load)) },
            comments.next?.let(::load),
        )
    }

    /** The newest messages of a running chat. [token] is [StreamInfo.getLiveChatContinuation] or [ChatPage.next]. */
    suspend fun liveChat(token: String): ChatPage = io {
        val chat = LiveChat(innerTube.more("live_chat/get_live_chat", token))
        ChatPage(chat.messages, chat.next, chat.waitMs, chat.allMessages)
    }

    /**
     * What was written in the chat of an ended stream from [positionMs] on. [token] is
     * [WatchExtras.chatReplay], also after a jump, or [ChatReplayPage.next] to read on.
     */
    suspend fun chatReplay(token: String, positionMs: Long): ChatReplayPage = io {
        val chat = LiveChat(
            innerTube.post("live_chat/get_live_chat_replay") {
                put("continuation", token)
                putJsonObject("currentPlayerState") { put("playerOffsetMs", positionMs.toString()) }
            },
        )
        ChatReplayPage(chat.messages, chat.next, chat.allMessages)
    }

    // Shared

    private suspend fun more(endpoint: String, token: String): ResultPage<MediaItemRef> =
        io { pageOf(endpoint, InnerTubeItems.page(innerTube.more(endpoint, token))) }

    private fun pageOf(endpoint: String, page: ItemPage): ResultPage<MediaItemRef> =
        ResultPage(page.items, page.next?.let { { more(endpoint, it) } })

    /** For everything that somebody is waiting for. */
    private suspend fun <T> io(block: suspend () -> T): T = gate.now(block)

    /**
     * Null when [block] fails. For what has another way or can be left out, but not when YouTube
     * asks to slow down: one more request would only make that worse.
     */
    private inline fun <T> attempt(block: () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: ReCaptchaException) {
        throw e
    } catch (_: Exception) {
        null
    }

    companion object {
        private const val CHANNEL_HOME = "EghmZWF0dXJlZPIGBAoCMgA%3D"
        private const val CHANNEL_VIDEOS = "EgZ2aWRlb3PyBgQKAjoA"
        private const val CHANNEL_SHORTS = "EgZzaG9ydHPyBgUKA5oBAA%3D%3D"
        private const val CHANNEL_POSTS = "EgVwb3N0c_IGBAoCSgA%3D"
        private const val CHANNEL_SEARCH = "EgZzZWFyY2jyBgQKAloA"
        private const val DAY_MS = 24 * 60 * 60_000L

        /** Without it a mix starts again instead of going on after a video. */
        private const val MIX_GOES_ON = "OAE%3D"

        /** Each request for more of a mix brings about 25 videos. */
        private const val MAX_OF_MIX = 100
        private const val WATCHING = "watching"

        /** Some news channels start a new stream every hour. */
        private const val MAX_STREAMS_TO_CHECK = 3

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

        fun Description.asHtml(): String = when (type) {
            Description.Type.HTML -> content
            else -> RichText.escape(content)
        }

        /** Sharp enough for a TV card without downloading the full-size image. */
        private fun List<Image>.best(maxWidth: Int = 720): String? =
            (filter { it.width in 1..maxWidth }.maxByOrNull { it.width } ?: minByOrNull { it.width } ?: firstOrNull())?.url
    }
}
