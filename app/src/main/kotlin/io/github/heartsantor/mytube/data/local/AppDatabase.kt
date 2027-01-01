package io.github.heartsantor.mytube.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        VideoEntity::class,
        HistoryEntity::class,
        SubscriptionEntity::class,
        FeedEntity::class,
        PlaylistEntity::class,
        PlaylistItemEntity::class,
        SavedPlaylistEntity::class,
        SearchEntity::class,
        HiddenChannelEntity::class,
        SuggestionEntity::class,
    ],
    version = 1,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun videos(): VideoDao
    abstract fun history(): HistoryDao
    abstract fun subscriptions(): SubscriptionDao
    abstract fun feed(): FeedDao
    abstract fun playlists(): PlaylistDao
    abstract fun searches(): SearchDao
    abstract fun hiddenChannels(): HiddenChannelDao
    abstract fun suggestions(): SuggestionDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "mytube.db")
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        // Names of the two built-in playlists are translated in the UI.
                        db.execSQL(
                            "INSERT INTO playlists (id, name, createdAt) VALUES (1, 'Watch later', 0), (2, 'Favorites', 0)",
                        )
                    }
                })
                .build()
    }
}
