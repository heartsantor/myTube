package io.github.heartsantor.mytube.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.RemotePlaylist
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.VideoProgress
import kotlinx.serialization.Serializable

/** Video details shared by history, playlists, the feed and suggestions. */
@Serializable
@Entity(tableName = "videos")
data class VideoEntity(
    @PrimaryKey val id: String,
    val title: String,
    val channelId: String,
    val channelName: String,
    val channelAvatar: String?,
    val thumbnail: String?,
    val durationSec: Long,
    val views: Long,
    val publishedText: String?,
    val publishedAt: Long?,
    val isLive: Boolean,
    val isShort: Boolean,
)

@Serializable
@Entity(tableName = "history", indices = [Index("watchedAt")])
data class HistoryEntity(
    @PrimaryKey val videoId: String,
    val positionMs: Long,
    val durationMs: Long,
    val watchedAt: Long,
)

@Serializable
@Entity(tableName = "subscriptions")
data class SubscriptionEntity(
    @PrimaryKey val channelId: String,
    val name: String,
    val avatar: String?,
    val subscribedAt: Long,
    val groupName: String? = null,
)

@Entity(tableName = "feed", indices = [Index("channelId"), Index("publishedAt")])
data class FeedEntity(
    @PrimaryKey val videoId: String,
    val channelId: String,
    val publishedAt: Long,
)

@Serializable
@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
) {
    companion object {
        /** Created with the database, so they always exist and cannot be deleted. */
        const val WATCH_LATER_ID = 1L
        const val FAVORITES_ID = 2L
    }
}

@Serializable
@Entity(
    tableName = "playlist_items",
    primaryKeys = ["playlistId", "videoId"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class PlaylistItemEntity(
    val playlistId: Long,
    val videoId: String,
    val position: Long,
)

@Serializable
@Entity(tableName = "saved_playlists")
data class SavedPlaylistEntity(
    @PrimaryKey val id: String,
    val title: String,
    val thumbnail: String?,
    val channelName: String,
    val videoCount: Long,
    val savedAt: Long,
)

@Serializable
@Entity(tableName = "searches")
data class SearchEntity(@PrimaryKey val query: String, val searchedAt: Long)

@Serializable
@Entity(tableName = "hidden_channels")
data class HiddenChannelEntity(
    @PrimaryKey val channelId: String,
    val name: String,
    val hiddenAt: Long,
)

/** Related videos of things already watched. They feed the "For you" row without any server. */
@Entity(tableName = "suggestions")
data class SuggestionEntity(
    @PrimaryKey val videoId: String,
    val score: Int,
    val updatedAt: Long,
)

data class HistoryRow(
    @Embedded val video: VideoEntity,
    val positionMs: Long,
    val durationMs: Long,
    val watchedAt: Long,
) {
    val progress get() = VideoProgress(positionMs, durationMs)
}

data class PlaylistSummary(
    val id: Long,
    val name: String,
    val videoCount: Int,
    val thumbnail: String?,
)

fun Video.toEntity() = VideoEntity(
    id, title, channelId, channelName, channelAvatar, thumbnail, durationSec, views,
    publishedText, publishedAt, isLive, isShort,
)

fun VideoEntity.toModel() = Video(
    id, title, channelId, channelName, channelAvatar, thumbnail, durationSec, views,
    publishedText, publishedAt, isLive, isShort,
)

fun SubscriptionEntity.toModel() = Channel(channelId, name, avatar)

fun SavedPlaylistEntity.toModel() = RemotePlaylist(id, title, thumbnail, channelName, videoCount)
