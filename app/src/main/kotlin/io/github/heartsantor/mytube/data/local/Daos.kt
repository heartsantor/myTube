package io.github.heartsantor.mytube.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.MapColumn
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import io.github.heartsantor.mytube.model.Video
import kotlinx.coroutines.flow.Flow

@Dao
interface VideoDao {
    /** Replaces what is there. Only for what comes from this database itself or from a backup. */
    @Upsert
    suspend fun upsert(videos: List<VideoEntity>)

    /** Every list leaves out something else about a video, so what is known already stays. */
    @Transaction
    suspend fun save(videos: List<Video>) {
        val now = System.currentTimeMillis()
        // Older versions of SQLite take no more than 999 values at once.
        videos.map(Video::toEntity).chunked(500).forEach { part ->
            val known = get(part.map { it.id }).associateBy { it.id }
            upsert(part.map { new -> known[new.id]?.let { new.completedBy(it, now) } ?: new })
        }
    }

    @Query("SELECT * FROM videos WHERE id IN (:ids)")
    suspend fun get(ids: List<String>): List<VideoEntity>

    @Query("SELECT * FROM videos")
    suspend fun all(): List<VideoEntity>

    @Query(
        """SELECT * FROM videos WHERE id IN (SELECT videoId FROM history WHERE watchedAt >= :from AND watchedAt < :until)
           OR id IN (SELECT videoId FROM watch_time WHERE lastAt >= :from AND lastAt < :until)
           OR id IN (SELECT videoId FROM suggestions WHERE updatedAt >= :from AND updatedAt < :until)""",
    )
    suspend fun rememberedBetween(from: Long, until: Long): List<VideoEntity>

    /** Drops details nothing refers to any more. */
    @Query(
        """DELETE FROM videos WHERE id NOT IN (SELECT videoId FROM history)
           AND id NOT IN (SELECT videoId FROM playlist_items)
           AND id NOT IN (SELECT videoId FROM feed)
           AND id NOT IN (SELECT videoId FROM suggestions)
           AND id NOT IN (SELECT videoId FROM ratings)
           AND id NOT IN (SELECT videoId FROM watch_time)
           AND id NOT IN (SELECT videoId FROM moments)
           AND id NOT IN (SELECT videoId FROM notifications)""",
    )
    suspend fun deleteUnused()

    /** Lists of Shorts do not say whose they are, but some of those are known from elsewhere. */
    @Query("SELECT v.id FROM videos v JOIN hidden_channels h ON h.channelId = v.channelId WHERE v.isShort")
    fun observeHiddenShorts(): Flow<List<String>>

    @Query("SELECT v.id FROM feed f JOIN videos v ON v.id = f.videoId WHERE f.channelId = :channelId AND v.isLive")
    suspend fun running(channelId: String): List<String>

    /** All streams of a channel except those that are still [running]. */
    @Query(
        """UPDATE videos SET isLive = 0, views = -1
           WHERE isLive AND id NOT IN (:running) AND id IN (SELECT videoId FROM feed WHERE channelId = :channelId)""",
    )
    suspend fun endStreams(channelId: String, running: List<String>)

    /** To be called after the page of a channel was read, so that it is not loaded again for what it does not tell. */
    @Query(
        """UPDATE videos SET durationSec = -1 WHERE durationSec = 0 AND NOT isLive AND NOT isShort
           AND id IN (SELECT videoId FROM feed WHERE channelId = :channelId AND publishedAt <= :now)""",
    )
    suspend fun giveUpDurations(channelId: String, now: Long)

    @Query(
        """UPDATE videos SET channelAvatar = :avatar WHERE channelAvatar IS NULL
           AND id IN (SELECT videoId FROM feed WHERE channelId = :channelId)""",
    )
    suspend fun addAvatar(channelId: String, avatar: String)
}

@Dao
interface HistoryDao {
    @Query(
        """SELECT v.*, h.positionMs, h.durationMs, h.watchedAt FROM history h
           JOIN videos v ON v.id = h.videoId
           ORDER BY h.watchedAt DESC LIMIT :limit""",
    )
    fun observe(limit: Int): Flow<List<HistoryRow>>

    /**
     * A video appears once for every day it was watched, and twice on the last of them: its own row knows
     * the exact time of that day, and is all there is for a video that was only opened for a moment.
     *
     * @param limit -1 for everything
     */
    @Query(
        """SELECT v.*, h.positionMs, h.durationMs, h.watchedAt FROM history h
           JOIN videos v ON v.id = h.videoId
           UNION ALL
           SELECT v.*, COALESCE(h.positionMs, 0), COALESCE(h.durationMs, 0), w.lastAt FROM watch_time w
           JOIN videos v ON v.id = w.videoId
           LEFT JOIN history h ON h.videoId = w.videoId
           ORDER BY watchedAt DESC LIMIT :limit""",
    )
    fun observeDays(limit: Int): Flow<List<HistoryRow>>

    /** Started but not finished, for "Continue watching". Shorts start again and again, so they are never finished. */
    @Query(
        """SELECT v.*, h.positionMs, h.durationMs, h.watchedAt FROM history h
           JOIN videos v ON v.id = h.videoId
           WHERE NOT v.isShort AND h.durationMs > 0 AND h.positionMs > 15000 AND h.positionMs < h.durationMs * 0.95
           ORDER BY h.watchedAt DESC LIMIT :limit""",
    )
    fun observeUnfinished(limit: Int): Flow<List<HistoryRow>>

    @Query("SELECT * FROM history")
    fun observeProgress(): Flow<List<HistoryEntity>>

    @Query("SELECT h.videoId, v.channelId FROM history h JOIN videos v ON v.id = h.videoId")
    suspend fun channels(): Map<@MapColumn("videoId") String, @MapColumn("channelId") String>

    @Query("SELECT videoId FROM history WHERE durationMs > 0 AND positionMs >= durationMs * 0.95")
    suspend fun finished(): List<String>

    @Query("SELECT NOT EXISTS(SELECT 1 FROM history)")
    fun observeIsEmpty(): Flow<Boolean>

    @Query("SELECT * FROM history WHERE videoId = :videoId")
    suspend fun get(videoId: String): HistoryEntity?

    @Query("SELECT * FROM history")
    suspend fun all(): List<HistoryEntity>

    @Query("SELECT * FROM history WHERE watchedAt >= :from AND watchedAt < :until")
    suspend fun between(from: Long, until: Long): List<HistoryEntity>

    @Upsert
    suspend fun upsert(items: List<HistoryEntity>)

    @Query("UPDATE history SET positionMs = :positionMs, durationMs = :durationMs, watchedAt = :now WHERE videoId = :videoId")
    suspend fun setPosition(videoId: String, positionMs: Long, durationMs: Long, now: Long): Int

    /** How many videos [deleteOlderThan] would take out, together with the one for the watch time. */
    @Query(
        """SELECT COUNT(*) FROM (SELECT videoId FROM history WHERE watchedAt < :before
           UNION SELECT videoId FROM watch_time WHERE lastAt < :before)""",
    )
    suspend fun countOlderThan(before: Long): Int

    @Query("DELETE FROM history WHERE videoId = :videoId")
    suspend fun delete(videoId: String)

    @Query("DELETE FROM history WHERE watchedAt >= :from AND watchedAt < :until")
    suspend fun deleteBetween(from: Long, until: Long)

    @Query("DELETE FROM history WHERE watchedAt < :before")
    suspend fun deleteOlderThan(before: Long)

    @Query("DELETE FROM history")
    suspend fun clear()
}

@Dao
interface SubscriptionDao {
    @Query("SELECT * FROM subscriptions ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<SubscriptionEntity>>

    @Query("SELECT * FROM subscriptions")
    suspend fun all(): List<SubscriptionEntity>

    @Upsert
    suspend fun upsert(items: List<SubscriptionEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMissing(items: List<SubscriptionEntity>)

    @Query("UPDATE subscriptions SET groupNames = :groups WHERE channelId = :channelId")
    suspend fun setGroups(channelId: String, groups: String?)

    @Query("UPDATE subscriptions SET bell = :bell WHERE channelId = :channelId")
    suspend fun setBell(channelId: String, bell: Bell)

    @Query("UPDATE subscriptions SET visitedAt = :at WHERE channelId = :channelId")
    suspend fun setVisited(channelId: String, at: Long)

    @Query("UPDATE subscriptions SET avatar = :avatar WHERE channelId = :channelId AND avatar IS NOT :avatar")
    suspend fun setAvatar(channelId: String, avatar: String)

    @Query("SELECT * FROM subscriptions WHERE channelId = :channelId")
    fun observe(channelId: String): Flow<SubscriptionEntity?>

    @Query("DELETE FROM subscriptions WHERE channelId = :channelId")
    suspend fun delete(channelId: String)
}

@Dao
interface FeedDao {
    @Query(
        """SELECT v.* FROM feed f JOIN videos v ON v.id = f.videoId
           JOIN subscriptions s ON s.channelId = f.channelId
           WHERE (:group IS NULL OR instr(char(10) || s.groupNames || char(10), char(10) || :group || char(10))) AND (:channelId IS NULL OR f.channelId = :channelId)
           ORDER BY f.publishedAt DESC LIMIT 500""",
    )
    fun observe(group: String?, channelId: String?): Flow<List<VideoEntity>>

    /**
     * Ignored when present: the first upload time seen is the most precise one.
     * Returns -1 for those.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(items: List<FeedEntity>): List<Long>

    @Query("SELECT videoId FROM feed WHERE channelId = :channelId")
    suspend fun videoIds(channelId: String): List<String>

    /** Channels with videos whose duration only their page can tell. The one with the newest comes first. */
    @Query(
        """SELECT f.channelId FROM feed f JOIN videos v ON v.id = f.videoId
           WHERE v.durationSec = 0 AND NOT v.isLive AND NOT v.isShort AND f.publishedAt <= :now
           GROUP BY f.channelId ORDER BY MAX(f.publishedAt) DESC""",
    )
    suspend fun withoutDurations(now: Long): List<String>

    /** Planned videos may start at another time than announced. */
    @Query(
        """UPDATE feed SET publishedAt = COALESCE((SELECT publishedAt FROM videos WHERE id = feed.videoId), :now)
           WHERE videoId IN (SELECT f.videoId FROM feed f JOIN videos v ON v.id = f.videoId
             WHERE f.publishedAt IS NOT v.publishedAt AND (f.publishedAt > :now OR v.publishedAt > :now))""",
    )
    suspend fun followPlans(now: Long)

    /** When each channel last uploaded something. */
    @Query("SELECT channelId, MAX(publishedAt) AS publishedAt, '' AS videoId FROM feed GROUP BY channelId")
    fun observeNewest(): Flow<List<FeedEntity>>

    /** Keeps the last upload of each subscribed channel, which shows how long it has been silent. */
    @Query(
        """DELETE FROM feed WHERE publishedAt < :before AND (
             channelId NOT IN (SELECT channelId FROM subscriptions)
             OR EXISTS (SELECT 1 FROM feed newer WHERE newer.channelId = feed.channelId AND newer.publishedAt > feed.publishedAt))""",
    )
    suspend fun deleteOlderThan(before: Long)
}

@Dao
interface PlaylistDao {
    @Query(
        """SELECT p.id, p.name, p.createdAt, p.usedAt, p.sort, p.description, p.cover,
             (SELECT COUNT(*) FROM playlist_items i WHERE i.playlistId = p.id) AS videoCount,
             COALESCE(
               (SELECT v.thumbnail FROM playlist_items i JOIN videos v ON v.id = i.videoId
                WHERE i.playlistId = p.id AND i.videoId = p.cover),
               (SELECT v.thumbnail FROM playlist_items i JOIN videos v ON v.id = i.videoId
                WHERE i.playlistId = p.id ORDER BY i.position DESC LIMIT 1)) AS thumbnail
           FROM playlists p ORDER BY p.id""",
    )
    fun observeSummaries(): Flow<List<PlaylistSummary>>

    @Query(
        """SELECT v.* FROM playlist_items i JOIN videos v ON v.id = i.videoId
           WHERE i.playlistId = :playlistId ORDER BY i.position DESC""",
    )
    fun observeVideos(playlistId: Long): Flow<List<VideoEntity>>

    @Query("SELECT * FROM playlist_items WHERE playlistId = :playlistId ORDER BY position DESC")
    fun observeItems(playlistId: Long): Flow<List<PlaylistItemEntity>>

    @Query("SELECT * FROM playlist_items WHERE playlistId = :playlistId AND videoId = :videoId")
    suspend fun item(playlistId: Long, videoId: String): PlaylistItemEntity?

    @Query("SELECT playlistId FROM playlist_items WHERE videoId = :videoId")
    fun observeContaining(videoId: String): Flow<List<Long>>

    @Query("SELECT * FROM playlists")
    suspend fun all(): List<PlaylistEntity>

    @Query("SELECT * FROM playlist_items")
    suspend fun allItems(): List<PlaylistItemEntity>

    @Insert
    suspend fun create(playlist: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :name, description = :description WHERE id = :id")
    suspend fun describe(id: Long, name: String, description: String)

    @Query("UPDATE playlists SET cover = :videoId WHERE id = :id")
    suspend fun setCover(id: Long, videoId: String?)

    @Query("UPDATE playlists SET sort = :sort WHERE id = :id")
    suspend fun setSort(id: Long, sort: PlaylistSort)

    @Query("UPDATE playlists SET usedAt = :at WHERE id = :id")
    suspend fun setUsed(id: Long, at: Long)

    @Query("UPDATE playlist_items SET position = :position WHERE playlistId = :playlistId AND videoId = :videoId")
    suspend fun setPosition(playlistId: Long, videoId: String, position: Long)

    /** Stores a new order; the first id is shown first. */
    @Transaction
    suspend fun reorder(playlistId: Long, videoIds: List<String>) =
        videoIds.forEachIndexed { i, id -> setPosition(playlistId, id, (videoIds.size - i).toLong()) }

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
    suspend fun append(playlistId: Long, videoIds: List<String>, now: Long) {
        val last = lastPosition(playlistId)
        insertItems(videoIds.mapIndexed { i, id -> PlaylistItemEntity(playlistId, id, last + i + 1, now) })
        setUsed(playlistId, now)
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
             AND s.videoId NOT IN (SELECT videoId FROM not_interested)
             AND s.videoId NOT IN (SELECT videoId FROM ratings WHERE liked = 0)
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

    @Query("SELECT * FROM suggestions WHERE updatedAt >= :from AND updatedAt < :until")
    suspend fun between(from: Long, until: Long): List<SuggestionEntity>

    @Upsert
    suspend fun upsert(items: List<SuggestionEntity>)

    @Query("DELETE FROM suggestions WHERE updatedAt >= :from AND updatedAt < :until")
    suspend fun deleteBetween(from: Long, until: Long)

    @Query("DELETE FROM suggestions WHERE updatedAt < :before")
    suspend fun deleteOlderThan(before: Long)

    @Query("DELETE FROM suggestions")
    suspend fun clear()
}

@Dao
interface RatingDao {
    @Query("SELECT liked FROM ratings WHERE videoId = :videoId")
    fun observe(videoId: String): Flow<Boolean?>

    @Query("SELECT * FROM ratings WHERE videoId = :videoId")
    suspend fun get(videoId: String): RatingEntity?

    @Query("SELECT v.* FROM ratings r JOIN videos v ON v.id = r.videoId WHERE r.liked = 1 ORDER BY r.ratedAt DESC")
    fun observeLiked(): Flow<List<VideoEntity>>

    @Query("SELECT * FROM ratings")
    suspend fun all(): List<RatingEntity>

    @Upsert
    suspend fun upsert(items: List<RatingEntity>)

    @Query("DELETE FROM ratings WHERE videoId = :videoId")
    suspend fun delete(videoId: String)
}

@Dao
interface WatchTimeDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(item: WatchTimeEntity): Long

    @Query("UPDATE watch_time SET watchedMs = watchedMs + :ms, lastAt = :now WHERE day = :day AND videoId = :videoId")
    suspend fun increase(day: Long, videoId: String, ms: Long, now: Long)

    @Transaction
    suspend fun add(day: Long, videoId: String, isShort: Boolean, ms: Long, now: Long) {
        if (insert(WatchTimeEntity(day, videoId, isShort, ms, now)) == -1L) increase(day, videoId, ms, now)
    }

    @Query(
        """SELECT day, SUM(watchedMs) AS watchedMs, SUM(CASE WHEN isShort THEN watchedMs ELSE 0 END) AS shortsMs
           FROM watch_time WHERE day >= :since GROUP BY day ORDER BY day""",
    )
    fun observeDays(since: Long): Flow<List<DayTotal>>

    @Query("SELECT * FROM watch_time")
    suspend fun all(): List<WatchTimeEntity>

    @Query("SELECT * FROM watch_time WHERE videoId = :videoId")
    suspend fun get(videoId: String): List<WatchTimeEntity>

    @Query("SELECT * FROM watch_time WHERE lastAt >= :from AND lastAt < :until")
    suspend fun between(from: Long, until: Long): List<WatchTimeEntity>

    @Upsert
    suspend fun upsert(items: List<WatchTimeEntity>)

    @Query("DELETE FROM watch_time WHERE videoId = :videoId")
    suspend fun delete(videoId: String)

    @Query("DELETE FROM watch_time WHERE lastAt >= :from AND lastAt < :until")
    suspend fun deleteBetween(from: Long, until: Long)

    @Query("DELETE FROM watch_time WHERE lastAt < :before")
    suspend fun deleteOlderThan(before: Long)

    @Query("DELETE FROM watch_time")
    suspend fun clear()
}

@Dao
interface ChannelSettingsDao {
    @Query("SELECT * FROM channel_settings ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<ChannelSettingsEntity>>

    @Query("SELECT * FROM channel_settings WHERE channelId = :channelId")
    fun observe(channelId: String): Flow<ChannelSettingsEntity?>

    @Query("SELECT * FROM channel_settings WHERE channelId = :channelId")
    suspend fun get(channelId: String): ChannelSettingsEntity?

    @Query("SELECT * FROM channel_settings")
    suspend fun all(): List<ChannelSettingsEntity>

    @Upsert
    suspend fun upsert(items: List<ChannelSettingsEntity>)

    @Query("DELETE FROM channel_settings WHERE channelId = :channelId")
    suspend fun delete(channelId: String)
}

@Dao
interface NotInterestedDao {
    @Query("SELECT * FROM not_interested ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<NotInterestedEntity>>

    @Query("SELECT * FROM not_interested")
    suspend fun all(): List<NotInterestedEntity>

    @Upsert
    suspend fun upsert(items: List<NotInterestedEntity>)

    @Query("DELETE FROM not_interested WHERE videoId = :videoId")
    suspend fun delete(videoId: String)

    @Query("DELETE FROM not_interested")
    suspend fun clear()
}

@Dao
interface MomentDao {
    @Query("SELECT * FROM moments WHERE videoId = :videoId ORDER BY positionMs")
    fun observe(videoId: String): Flow<List<MomentEntity>>

    @Query(
        """SELECT v.*, m.id AS momentId, m.positionMs AS momentMs, m.note, m.createdAt FROM moments m
           JOIN videos v ON v.id = m.videoId ORDER BY m.createdAt DESC""",
    )
    fun observeAll(): Flow<List<MomentRow>>

    @Query("SELECT * FROM moments")
    suspend fun all(): List<MomentEntity>

    @Upsert
    suspend fun upsert(items: List<MomentEntity>)

    @Query("DELETE FROM moments WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface NotificationDao {
    @Query(
        """SELECT v.*, n.createdAt, n.seen FROM notifications n JOIN videos v ON v.id = n.videoId
           ORDER BY n.createdAt DESC LIMIT 200""",
    )
    fun observeAll(): Flow<List<NotificationRow>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(items: List<NotificationEntity>)

    @Query("UPDATE notifications SET seen = 1")
    suspend fun markAllSeen()

    @Query("DELETE FROM notifications WHERE videoId = :videoId")
    suspend fun delete(videoId: String)

    @Query("DELETE FROM notifications WHERE createdAt < :before")
    suspend fun deleteOlderThan(before: Long)
}
