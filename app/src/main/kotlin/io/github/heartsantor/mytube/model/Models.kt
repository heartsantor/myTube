package io.github.heartsantor.mytube.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/** Anything that can appear as a card in a list. */
sealed interface MediaItemRef {
    val key: String
}

@Immutable
@Serializable
data class Video(
    val id: String,
    val title: String,
    val channelId: String = "",
    val channelName: String = "",
    val channelAvatar: String? = null,
    val thumbnail: String? = null,
    val durationSec: Long = 0,
    /** People watching now for a live stream, people waiting for an upcoming one. -1 when unknown. */
    val views: Long = -1,
    /** YouTube's own English text. Screens should format [publishedAt] instead. */
    val publishedText: String? = null,
    /** Rounded like the text in lists, for example to a whole year. In the future for upcoming streams. */
    val publishedAt: Long? = null,
    val isLive: Boolean = false,
    val isShort: Boolean = false,
    /** A few silent seconds of the video as a moving picture. Many lists have it, but not all. */
    val moving: String? = null,
) : MediaItemRef {
    override val key get() = "v:$id"
    val url get() = YouTubeIds.videoUrl(id)

    /** A premiere or a stream that has not started yet. */
    val isUpcoming get() = publishedAt != null && publishedAt > System.currentTimeMillis()
}

@Immutable
@Serializable
data class Channel(
    val id: String,
    val name: String,
    val avatar: String? = null,
    val subscribers: Long = -1,
    val verified: Boolean = false,
) : MediaItemRef {
    override val key get() = "c:$id"
}

@Immutable
@Serializable
data class RemotePlaylist(
    val id: String,
    val title: String,
    val thumbnail: String? = null,
    val channelName: String = "",
    val videoCount: Long = -1,
) : MediaItemRef {
    override val key get() = "p:$id"
}

/** A video plus how far it has been watched. */
@Immutable
data class VideoProgress(val positionMs: Long, val durationMs: Long) {
    val fraction: Float
        get() = if (durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
}

/** Seen to the end or nearly so; hardly anybody watches the credits. The history in the database is asked with the same limit. */
val VideoProgress?.isWatched: Boolean get() = this != null && fraction >= 0.95f

@Immutable
data class Chapter(val title: String, val startMs: Long, val thumbnail: String?)

@Immutable
data class Comment(
    val id: String,
    val author: String,
    val authorAvatar: String?,
    val textHtml: String,
    val publishedText: String?,
    val likes: String?,
    val replyCount: Int,
    val pinned: Boolean,
    val hearted: Boolean,
    val byUploader: Boolean,
    val authorId: String = "",
    val publishedAt: Long? = null,
    val edited: Boolean = false,
    val verified: Boolean = false,
    /** The owner of the video is among those who replied. */
    val creatorReplied: Boolean = false,
)

/** A message in the chat of a live stream. */
@Immutable
data class ChatMessage(
    val id: String,
    val author: String,
    val authorId: String,
    val authorAvatar: String?,
    val textHtml: String,
    val kind: Kind,
    /** Where in the stream it was written, only known in a replay. */
    val positionMs: Long? = null,
    val sentAt: Long? = null,
    val byOwner: Boolean = false,
    val byModerator: Boolean = false,
    val byMember: Boolean = false,
    val verified: Boolean = false,
    /** What was paid, such as "US$5.00". */
    val amount: String? = null,
    /** Background chosen by YouTube for paid messages, as ARGB. */
    val color: Int? = null,
    /** A paid sticker or a gift. */
    val image: String? = null,
) {
    enum class Kind { TEXT, SUPER_CHAT, STICKER, MEMBERSHIP, GIFT }
}

/** A text post of a channel, with what is attached to it. */
@Immutable
data class Post(
    val id: String,
    val channel: Channel,
    val textHtml: String,
    val publishedText: String?,
    val publishedAt: Long?,
    /** Rounded by YouTube, -1 when unknown. */
    val likes: Long,
    val comments: Long,
    val images: List<String> = emptyList(),
    val video: Video? = null,
    val playlist: RemotePlaylist? = null,
    val pollChoices: List<PollChoice> = emptyList(),
    val pollVotes: Long = -1,
) {
    val url get() = YouTubeIds.postUrl(id)
}

/** [share] is the part of all votes from 0 to 1, when YouTube tells it. */
@Immutable
data class PollChoice(val text: String, val image: String?, val share: Float?)
