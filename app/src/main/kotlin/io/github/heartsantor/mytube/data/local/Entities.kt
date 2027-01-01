package io.github.heartsantor.mytube.data.local

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.RemotePlaylist
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.VideoProgress
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNames
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive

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
    /** 0 when unknown, and -1 when the page of the channel does not tell it either. */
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

/** Which new videos of a channel the user wants to hear about. */
enum class Bell { OFF, LONG, ALL }

/** Backups once only knew on and off. */
internal object BellSerializer : KSerializer<Bell> {
    override val descriptor = PrimitiveSerialDescriptor("Bell", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: Bell) = encoder.encodeString(value.name)
    override fun deserialize(decoder: Decoder): Bell {
        val value = (decoder as JsonDecoder).decodeJsonElement().jsonPrimitive
        return if (value.booleanOrNull == true) Bell.ALL else Bell.entries.find { it.name == value.content } ?: Bell.OFF
    }
}

@OptIn(ExperimentalSerializationApi::class)
@Serializable
@Entity(tableName = "subscriptions")
data class SubscriptionEntity(
    @PrimaryKey val channelId: String,
    val name: String,
    val avatar: String?,
    val subscribedAt: Long,
    /** One in each line, see [joinGroups]. */
    @JsonNames("groupName") val groupNames: String? = null,
    @ColumnInfo(defaultValue = "OFF") @JsonNames("notify") @Serializable(BellSerializer::class) val bell: Bell = Bell.OFF,
    /** Uploads after this moment count as new. */
    @ColumnInfo(defaultValue = "0") val visitedAt: Long = 0,
) {
    val groups: List<String> get() = groupNames?.split('\n').orEmpty()
    val rings get() = bell != Bell.OFF

    fun ringsFor(video: Video) = bell == Bell.ALL || bell == Bell.LONG && !video.isShort
}

/** The form in which the groups of a channel are stored. */
fun joinGroups(groups: List<String>): String? =
    groups.map { it.replace('\n', ' ').trim() }.filter(String::isNotEmpty).distinct().joinToString("\n").ifEmpty { null }

@Entity(tableName = "feed", indices = [Index("channelId"), Index("publishedAt")])
data class FeedEntity(
    @PrimaryKey val videoId: String,
    val channelId: String,
    val publishedAt: Long,
)

enum class PlaylistSort { MANUAL, ADDED_NEWEST, ADDED_OLDEST, PUBLISHED_NEWEST, PUBLISHED_OLDEST, POPULAR, TITLE, SHORTEST }

@Serializable
@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
    @ColumnInfo(defaultValue = "MANUAL") val sort: PlaylistSort = PlaylistSort.MANUAL,
    /** When a video was last added, so lists in use come first. */
    @ColumnInfo(defaultValue = "0") val usedAt: Long = 0,
    @ColumnInfo(defaultValue = "") val description: String = "",
    /** The video whose picture stands for the list. Null, or one that is not in the list any more, means the first one. */
    val cover: String? = null,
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
    /** The highest position is shown first. */
    val position: Long,
    @ColumnInfo(defaultValue = "0") val addedAt: Long = 0,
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
@Serializable
@Entity(tableName = "suggestions")
data class SuggestionEntity(
    @PrimaryKey val videoId: String,
    val score: Int,
    val updatedAt: Long,
)

/** A like or dislike. It stays on the device; YouTube never hears about it. */
@Serializable
@Entity(tableName = "ratings", indices = [Index("ratedAt")])
data class RatingEntity(
    @PrimaryKey val videoId: String,
    val liked: Boolean,
    val ratedAt: Long,
)

/** How long a video was really watched on one day. The source of all statistics and reminders. */
@Serializable
@Entity(tableName = "watch_time", primaryKeys = ["day", "videoId"], indices = [Index("lastAt")])
data class WatchTimeEntity(
    /** Days since 1970 in the time zone of the device. */
    val day: Long,
    val videoId: String,
    val isShort: Boolean,
    val watchedMs: Long,
    val lastAt: Long,
)

/** What the user prefers for one channel. Null means: as everywhere. */
@Serializable
@Entity(tableName = "channel_settings")
data class ChannelSettingsEntity(
    @PrimaryKey val channelId: String,
    val name: String,
    val speed: Float? = null,
    val subtitles: Boolean? = null,
    val sponsorBlock: Boolean? = null,
)

/** "Not interested": never suggested again. */
@Serializable
@Entity(tableName = "not_interested")
data class NotInterestedEntity(@PrimaryKey val videoId: String, val title: String, val addedAt: Long)

/** A place in a video the user wants to find again. */
@Serializable
@Entity(tableName = "moments", indices = [Index("videoId")])
data class MomentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val videoId: String,
    val positionMs: Long,
    val note: String,
    val createdAt: Long,
)

/** New videos the user was told about, for the page behind the bell. */
@Entity(tableName = "notifications", indices = [Index("createdAt")])
data class NotificationEntity(
    @PrimaryKey val videoId: String,
    val createdAt: Long,
    val seen: Boolean = false,
)

data class NotificationRow(@Embedded val video: VideoEntity, val createdAt: Long, val seen: Boolean)

data class MomentRow(
    @Embedded val video: VideoEntity,
    val momentId: Long,
    val momentMs: Long,
    val note: String,
    val createdAt: Long,
)

data class DayTotal(val day: Long, val watchedMs: Long, val shortsMs: Long)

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
    val createdAt: Long,
    val usedAt: Long,
    val sort: PlaylistSort,
    val description: String = "",
    val cover: String? = null,
)

fun Video.toEntity() = VideoEntity(
    id, title, channelId, channelName, channelAvatar, thumbnail, durationSec, views,
    publishedText, publishedAt, isLive, isShort,
)

fun VideoEntity.toModel() = Video(
    id, title, channelId, channelName, channelAvatar, thumbnail, durationSec.coerceAtLeast(0), views,
    publishedText, publishedAt, isLive, isShort,
)

/** Takes from [old] what is missing here, or was more exact there. */
internal fun VideoEntity.completedBy(old: VideoEntity, now: Long): VideoEntity {
    val dated = if (old.isDatedBetterThan(this, now)) old else this
    return copy(
        title = title.ifEmpty { old.title },
        channelId = channelId.ifEmpty { old.channelId },
        channelName = channelName.ifEmpty { old.channelName },
        channelAvatar = channelAvatar ?: old.channelAvatar,
        thumbnail = thumbnail ?: old.thumbnail,
        durationSec = if (durationSec == 0L) old.durationSec else durationSec,
        // For a running stream they are the people who watch it now.
        views = if (views < 0 && isLive == old.isLive) old.views else views,
        publishedText = dated.publishedText,
        publishedAt = dated.publishedAt,
        isShort = isShort || old.isShort,
    )
}

/** "2 days ago" only becomes less exact. And a stream counts from its start, not from when it was announced. */
private fun VideoEntity.isDatedBetterThan(new: VideoEntity, now: Long): Boolean {
    val date = publishedAt ?: return false
    if (date > now) return false
    val newDate = new.publishedAt ?: return true
    return new.isDateRounded || (!isDateRounded && date > newDate)
}

private val VideoEntity.isDateRounded get() = publishedText.orEmpty().endsWith("ago")

fun SubscriptionEntity.toModel() = Channel(channelId, name, avatar)

fun SavedPlaylistEntity.toModel() = RemotePlaylist(id, title, thumbnail, channelName, videoCount)
