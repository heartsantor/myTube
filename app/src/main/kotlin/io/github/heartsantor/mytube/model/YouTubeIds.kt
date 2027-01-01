package io.github.heartsantor.mytube.model

/** Converts between YouTube URLs and the short ids stored in the database. */
object YouTubeIds {
    private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
    private val HOSTS = setOf(
        "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com",
        "youtu.be", "www.youtube-nocookie.com",
    )

    sealed interface Link {
        data class Video(val id: String, val startSec: Long = 0, val playlistId: String? = null) : Link
        data class Channel(val id: String) : Link
        data class Playlist(val id: String) : Link
    }

    fun videoUrl(id: String) = "https://www.youtube.com/watch?v=$id"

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

    fun playlistIdFromUrl(url: String): String = url.substringAfter("list=").substringBefore('&')

    /** Understands links typed, shared or opened from another app. Null when it is not a YouTube link. */
    fun parse(input: String): Link? {
        val text = Regex("https?://\\S+").find(input)?.value ?: input.trim()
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

        fun video(id: String?) =
            id?.takeIf(VIDEO_ID::matches)?.let { Link.Video(it, start, query["list"]) }

        return when {
            host == "youtu.be" -> video(segments[0])
            segments[0] == "watch" -> video(query["v"])
            segments[0] in setOf("shorts", "embed", "live", "v") -> video(segments.getOrNull(1))
            segments[0] == "playlist" -> query["list"]?.let(Link::Playlist)
            segments[0] == "channel" -> segments.getOrNull(1)?.let(Link::Channel)
            segments[0] == "c" || segments[0] == "user" ->
                segments.getOrNull(1)?.let { Link.Channel("${segments[0]}/$it") }
            segments[0].startsWith("@") -> Link.Channel(segments[0])
            else -> null
        }
    }

    /** "90", "90s" and "1h2m3s" all work. */
    internal fun parseTimestamp(value: String?): Long {
        if (value.isNullOrEmpty()) return 0
        value.toLongOrNull()?.let { return it }
        val match = Regex("(?:(\\d+)h)?(?:(\\d+)m)?(?:(\\d+)s)?").matchEntire(value) ?: return 0
        val (h, m, s) = match.destructured
        return (h.toLongOrNull() ?: 0) * 3600 + (m.toLongOrNull() ?: 0) * 60 + (s.toLongOrNull() ?: 0)
    }
}
