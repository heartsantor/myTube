package io.github.heartsantor.mytube.data.local

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RenameColumn
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.AutoMigrationSpec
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
        RatingEntity::class,
        WatchTimeEntity::class,
        ChannelSettingsEntity::class,
        NotInterestedEntity::class,
        MomentEntity::class,
        NotificationEntity::class,
    ],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2, spec = AppDatabase.SeveralGroups::class)],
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
    abstract fun ratings(): RatingDao
    abstract fun watchTime(): WatchTimeDao
    abstract fun channelSettings(): ChannelSettingsDao
    abstract fun notInterested(): NotInterestedDao
    abstract fun moments(): MomentDao
    abstract fun notifications(): NotificationDao
    abstract fun backup(): BackupDao

    /** The name of a single group already is a list with one line. */
    @RenameColumn(tableName = "subscriptions", fromColumnName = "groupName", toColumnName = "groupNames")
    internal class SeveralGroups : AutoMigrationSpec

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
