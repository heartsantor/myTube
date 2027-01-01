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
    val views: Long = -1,
    val publishedText: String? = null,
    val publishedAt: Long? = null,
    val isLive: Boolean = false,
    val isShort: Boolean = false,
) : MediaItemRef {
    override val key get() = "v:$id"
    val url get() = YouTubeIds.videoUrl(id)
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
)
