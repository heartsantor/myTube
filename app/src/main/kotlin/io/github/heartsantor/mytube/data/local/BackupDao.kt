package io.github.heartsantor.mytube.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert

/** What only backups and imports need. */
@Dao
interface BackupDao {
    @Upsert
    suspend fun upsertPlaylists(playlists: List<PlaylistEntity>)

    @Upsert
    suspend fun upsertItems(items: List<PlaylistItemEntity>)

    @Query("SELECT * FROM suggestions")
    suspend fun suggestions(): List<SuggestionEntity>

    /** Videos whose title is only a link, because the imported file did not know it. */
    @Query("SELECT id FROM videos WHERE title = :prefix || id")
    suspend fun untitled(prefix: String): List<String>

    @Query("UPDATE videos SET title = :title, channelName = :channelName WHERE id = :id")
    suspend fun setTitle(id: String, title: String, channelName: String)

    @Query("DELETE FROM subscriptions")
    suspend fun clearSubscriptions()

    @Query("DELETE FROM playlists WHERE id > 2")
    suspend fun deleteOwnPlaylists()

    @Query("DELETE FROM playlist_items")
    suspend fun clearPlaylistItems()

    @Query("DELETE FROM saved_playlists")
    suspend fun clearSavedPlaylists()

    @Transaction
    suspend fun clearPlaylists() {
        clearPlaylistItems()
        deleteOwnPlaylists()
        clearSavedPlaylists()
    }

    @Query("DELETE FROM ratings")
    suspend fun clearRatings()

    @Query("DELETE FROM moments")
    suspend fun clearMoments()

    @Query("DELETE FROM hidden_channels")
    suspend fun clearHiddenChannels()

    @Query("DELETE FROM channel_settings")
    suspend fun clearChannelSettings()
}
