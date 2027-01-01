package io.github.heartsantor.mytube.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface VideoDao {
    @Upsert
    suspend fun upsert(videos: List<VideoEntity>)

    @Query("SELECT * FROM videos")
    suspend fun all(): List<VideoEntity>

    /** Drops details nothing refers to any more. */
    @Query(
        """DELETE FROM videos WHERE id NOT IN (SELECT videoId FROM history)
           AND id NOT IN (SELECT videoId FROM playlist_items)
           AND id NOT IN (SELECT videoId FROM feed)
           AND id NOT IN (SELECT videoId FROM suggestions)""",
    )
    suspend fun deleteUnused()
}

@Dao
interface HistoryDao {
    @Query(
        """SELECT v.*, h.positionMs, h.durationMs, h.watchedAt FROM history h
           JOIN videos v ON v.id = h.videoId
           WHERE :query = '' OR v.title LIKE '%' || :query || '%' OR v.channelName LIKE '%' || :query || '%'
           ORDER BY h.watchedAt DESC""",
    )
    fun observe(query: String): Flow<List<HistoryRow>>

    /** Started but not finished, for "Continue watching". */
    @Query(
        """SELECT v.*, h.positionMs, h.durationMs, h.watchedAt FROM history h
           JOIN videos v ON v.id = h.videoId
           WHERE h.durationMs > 0 AND h.positionMs > 15000 AND h.positionMs < h.durationMs * 0.95
           ORDER BY h.watchedAt DESC LIMIT :limit""",
    )
    fun observeUnfinished(limit: Int): Flow<List<HistoryRow>>

    @Query("SELECT * FROM history")
    fun observeProgress(): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history WHERE videoId = :videoId")
    suspend fun get(videoId: String): HistoryEntity?

    @Query("SELECT * FROM history")
    suspend fun all(): List<HistoryEntity>

    @Upsert
    suspend fun upsert(items: List<HistoryEntity>)

    @Query("DELETE FROM history WHERE videoId = :videoId")
    suspend fun delete(videoId: String)

    @Query("DELETE FROM history")
    suspend fun clear()
}

@Dao
interface SubscriptionDao {
    @Query("SELECT * FROM subscriptions ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<SubscriptionEntity>>

    @Query("SELECT * FROM subscriptions")
    suspend fun all(): List<SubscriptionEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM subscriptions WHERE channelId = :channelId)")
    fun observeIsSubscribed(channelId: String): Flow<Boolean>

    @Upsert
    suspend fun upsert(items: List<SubscriptionEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMissing(items: List<SubscriptionEntity>)

    @Query("UPDATE subscriptions SET groupName = :group WHERE channelId = :channelId")
    suspend fun setGroup(channelId: String, group: String?)

    @Query("DELETE FROM subscriptions WHERE channelId = :channelId")
    suspend fun delete(channelId: String)
}

@Dao
interface FeedDao {
    @Query(
        """SELECT v.* FROM feed f JOIN videos v ON v.id = f.videoId
           JOIN subscriptions s ON s.channelId = f.channelId
           WHERE (:group IS NULL OR s.groupName = :group)
           ORDER BY f.publishedAt DESC LIMIT 500""",
    )
    fun observe(group: String?): Flow<List<VideoEntity>>

    /** Ignored when present: the first upload time seen is the most precise one. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(items: List<FeedEntity>)

    @Query("DELETE FROM feed WHERE channelId = :channelId")
    suspend fun deleteChannel(channelId: String)

    @Query("DELETE FROM feed WHERE publishedAt < :before")
    suspend fun deleteOlderThan(before: Long)
}

@Dao
interface PlaylistDao {
    @Query(
        """SELECT p.id, p.name,
             (SELECT COUNT(*) FROM playlist_items i WHERE i.playlistId = p.id) AS videoCount,
             (SELECT v.thumbnail FROM playlist_items i JOIN videos v ON v.id = i.videoId
              WHERE i.playlistId = p.id ORDER BY i.position DESC LIMIT 1) AS thumbnail
           FROM playlists p ORDER BY p.id""",
    )
    fun observeSummaries(): Flow<List<PlaylistSummary>>

    @Query(
        """SELECT v.* FROM playlist_items i JOIN videos v ON v.id = i.videoId
           WHERE i.playlistId = :playlistId ORDER BY i.position DESC""",
    )
    fun observeVideos(playlistId: Long): Flow<List<VideoEntity>>

    @Query("SELECT playlistId FROM playlist_items WHERE videoId = :videoId")
    fun observeContaining(videoId: String): Flow<List<Long>>

    @Query("SELECT * FROM playlists")
    suspend fun all(): List<PlaylistEntity>

    @Query("SELECT * FROM playlist_items")
    suspend fun allItems(): List<PlaylistItemEntity>

    @Insert
    suspend fun create(playlist: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("DELETE FROM playlists WHERE id = :id AND id > 2")
    suspend fun delete(id: Long)

    @Query("SELECT COALESCE(MAX(position), 0) FROM playlist_items WHERE playlistId = :playlistId")
    suspend fun lastPosition(playlistId: Long): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertItems(items: List<PlaylistItemEntity>)

    @Query("DELETE FROM playlist_items WHERE playlistId = :playlistId AND videoId = :videoId")
    suspend fun removeItem(playlistId: Long, videoId: String)

    /** Adds to the end, keeping the given order, and leaves videos that are already there alone. */
    @Transaction
    suspend fun append(playlistId: Long, videoIds: List<String>) {
        val last = lastPosition(playlistId)
        insertItems(videoIds.mapIndexed { i, id -> PlaylistItemEntity(playlistId, id, last + i + 1) })
    }

    @Query("SELECT * FROM saved_playlists ORDER BY savedAt DESC")
    fun observeSaved(): Flow<List<SavedPlaylistEntity>>

    @Query("SELECT * FROM saved_playlists")
    suspend fun allSaved(): List<SavedPlaylistEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM saved_playlists WHERE id = :id)")
    fun observeIsSaved(id: String): Flow<Boolean>

    @Upsert
    suspend fun save(items: List<SavedPlaylistEntity>)

    @Query("DELETE FROM saved_playlists WHERE id = :id")
    suspend fun unsave(id: String)
}

@Dao
interface SearchDao {
    @Query("SELECT query FROM searches WHERE query LIKE :prefix || '%' ORDER BY searchedAt DESC LIMIT :limit")
    fun observe(prefix: String, limit: Int): Flow<List<String>>

    @Query("SELECT * FROM searches")
    suspend fun all(): List<SearchEntity>

    @Upsert
    suspend fun upsert(items: List<SearchEntity>)

    @Query("DELETE FROM searches WHERE query = :query")
    suspend fun delete(query: String)

    @Query("DELETE FROM searches")
    suspend fun clear()
}

@Dao
interface HiddenChannelDao {
    @Query("SELECT * FROM hidden_channels ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<HiddenChannelEntity>>

    @Query("SELECT * FROM hidden_channels")
    suspend fun all(): List<HiddenChannelEntity>

    @Upsert
    suspend fun upsert(items: List<HiddenChannelEntity>)

    @Query("DELETE FROM hidden_channels WHERE channelId = :channelId")
    suspend fun delete(channelId: String)
}

@Dao
interface SuggestionDao {
    @Query(
        """SELECT v.* FROM suggestions s JOIN videos v ON v.id = s.videoId
           WHERE s.videoId NOT IN (SELECT videoId FROM history)
           ORDER BY s.score DESC, s.updatedAt DESC LIMIT :limit""",
    )
    fun observe(limit: Int): Flow<List<VideoEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(item: SuggestionEntity): Long

    @Query("UPDATE suggestions SET score = score + 1, updatedAt = :now WHERE videoId = :videoId")
    suspend fun raise(videoId: String, now: Long)

    /** Two steps, because SQLite only understands ON CONFLICT … DO UPDATE from Android 11 on. */
    @Transaction
    suspend fun bump(videoIds: List<String>, now: Long) {
        videoIds.forEach { id ->
            if (insert(SuggestionEntity(id, 1, now)) == -1L) raise(id, now)
        }
    }

    @Query(
        """DELETE FROM suggestions WHERE videoId NOT IN
           (SELECT videoId FROM suggestions ORDER BY updatedAt DESC LIMIT :keep)""",
    )
    suspend fun trim(keep: Int)

    @Query("DELETE FROM suggestions")
    suspend fun clear()
}
