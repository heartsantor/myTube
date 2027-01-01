package io.github.heartsantor.mytube.model

import java.net.URLDecoder

/** Converts between YouTube URLs and the short ids stored in the database. */
object YouTubeIds {
    private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
    private val WEB_LINK = Regex("https?://\\S+")
    private val TIMESTAMP = Regex("(?:(\\d+)h)?(?:(\\d+)m)?(?:(\\d+)s)?")
    private val VIDEO_PATHS = setOf("shorts", "embed", "live", "v")

    /** "Watch later" and the liked videos, which nobody can see without the account. */
    private val PRIVATE_LISTS = setOf("WL", "LL")
    private val HOSTS = setOf(
        "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com",
        "youtu.be", "www.youtube-nocookie.com",
    )

    /** What the website shows to somebody with an account is on the device here. */
    enum class Place(internal vararg val paths: String) {
        HOME, SUBSCRIPTIONS("feed/subscriptions"), HISTORY("feed/history"), LIBRARY("feed/you", "feed/library"),
        PLAYLISTS("feed/playlists"), WATCH_LATER, LIKED,
    }

    sealed interface Link {
        data class Video(val id: String, val startSec: Long = 0, val playlistId: String? = null, val isShort: Boolean = false) : Link

        /** @property tab the last part of the address when it leads to a part of the channel, such as "videos" */
        data class Channel(val id: String, val tab: String? = null) : Link
        data class Playlist(val id: String) : Link
        data class Post(val id: String) : Link
        data class Own(val place: Place) : Link

        /** A search on the website, or its page about a hashtag. */
        data class Search(val words: String) : Link

        /** Only YouTube knows what it is, for example a clip or what a channel streams right now. */
        data class Other(val url: String) : Link
    }

    fun videoUrl(id: String) = "https://www.youtube.com/watch?v=$id"

    /** The picture every video has, for those that came without one. */
    fun pictureUrl(videoId: String) = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

    fun postUrl(id: String) = "https://www.youtube.com/post/$id"

    fun playlistUrl(id: String) = "https://www.youtube.com/playlist?list=$id"

    /** Channel ids are either canonical ("UC…") or a path such as "@handle". */
    fun channelUrl(id: String) =
        if (id.startsWith("UC")) "https://www.youtube.com/channel/$id" else "https://www.youtube.com/$id"

    fun channelIdFromUrl(url: String?): String {
        val segments = url.orEmpty().substringAfter("youtube.com/", "").substringBefore('?').split('/')
        return when (segments[0]) {
            "channel" -> segments.getOrElse(1) { "" }
            "c", "user" -> segments.take(2).joinToString("/")
            // What follows is a tab, such as "/videos".
            else -> segments[0]
        }
    }

    fun videoIdFromUrl(url: String): String =
        (parse(url) as? Link.Video)?.id ?: url.substringAfter("v=").substringBefore('&')

    /** Understands links typed, shared or opened from another app. Null when it is not a YouTube link. */
    fun parse(input: String): Link? {
        val text = WEB_LINK.find(input)?.value ?: input.trim()
        val withoutScheme = text.removePrefix("https://").removePrefix("http://").removePrefix("vnd.youtube:")
        if (text.startsWith("vnd.youtube:")) {
            return VIDEO_ID.find(withoutScheme)?.let { Link.Video(it.value) }
        }
        val host = withoutScheme.substringBefore('/').lowercase()
        if (host !in HOSTS) return null

        val path = withoutScheme.substringAfter('/', "").substringBefore('?').substringBefore('#').trim('/')
        val query = withoutScheme.substringAfter('?', "").substringBefore('#').split('&')
            .mapNotNull { part -> part.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }
            .toMap()
        val segments = path.split('/')
        val start = parseTimestamp(query["t"] ?: query["start"])
        val name = segments.getOrNull(1)?.takeIf(String::isNotEmpty)
        // Without "https" somebody has typed it, and wants to find something.
        if (path.isEmpty()) return if (text.startsWith("http")) Link.Own(Place.HOME) else null
        Place.entries.find { path in it.paths }?.let { return Link.Own(it) }

        fun video(id: String?) = id?.takeIf(VIDEO_ID::matches)?.let {
            Link.Video(it, start, query["list"].takeIf { list -> list !in PRIVATE_LISTS }, isShort = segments[0] == "shorts")
        }

        fun channel(id: String, tab: String?): Link? = when {
            tab == "community" && query["lb"] != null -> query["lb"]?.let(Link::Post)
            tab == "live" -> null
            else -> Link.Channel(id, tab)
        }

        val link = when (segments[0]) {
            "watch" -> video(query["v"])
            in VIDEO_PATHS -> video(name)
            "playlist" -> when (val list = query["list"]) {
                null -> null
                "WL" -> Link.Own(Place.WATCH_LATER)
                "LL" -> Link.Own(Place.LIKED)
                else -> Link.Playlist(list)
            }
            "channel" -> name?.let { channel(it, segments.getOrNull(2)) }
            "c", "user" -> name?.let { channel("${segments[0]}/$it", segments.getOrNull(2)) }
            "post" -> name?.let(Link::Post)
            "hashtag" -> name?.let { Link.Search("#" + decoded(it)) }
            "results" -> query["search_query"]?.let { Link.Search(decoded(it)) }
            // Only YouTube Music calls it that.
            "search" -> query["q"]?.let { Link.Search(decoded(it)) }
            else -> if (segments[0].startsWith("@")) channel(segments[0], name) else null
        }
        return if (host == "youtu.be") video(segments[0]) else link ?: Link.Other("https://$withoutScheme")
    }

    private fun decoded(text: String) = runCatching { URLDecoder.decode(text, "UTF-8") }.getOrDefault(text)

    /** "90", "90s" and "1h2m3s" all work. */
    internal fun parseTimestamp(value: String?): Long {
        if (value.isNullOrEmpty()) return 0
        value.toLongOrNull()?.let { return it }
        val match = TIMESTAMP.matchEntire(value) ?: return 0
        val (h, m, s) = match.destructured
        return (h.toLongOrNull() ?: 0) * 3600 + (m.toLongOrNull() ?: 0) * 60 + (s.toLongOrNull() ?: 0)
    }
}
