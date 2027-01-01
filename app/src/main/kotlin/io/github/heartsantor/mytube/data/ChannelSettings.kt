package io.github.heartsantor.mytube.data

import io.github.heartsantor.mytube.data.local.AppDatabase
import io.github.heartsantor.mytube.data.local.ChannelSettingsEntity
import kotlinx.coroutines.flow.Flow

/** Playback preferences for single channels, such as a faster speed for one that talks slowly. */
class ChannelSettings(private val db: AppDatabase) {
    val all: Flow<List<ChannelSettingsEntity>> = db.channelSettings().observeAll()

    fun observe(channelId: String): Flow<ChannelSettingsEntity?> = db.channelSettings().observe(channelId)

    suspend fun get(channelId: String): ChannelSettingsEntity? = db.channelSettings().get(channelId)

    suspend fun update(channelId: String, name: String, change: (ChannelSettingsEntity) -> ChannelSettingsEntity) {
        val changed = change(get(channelId) ?: ChannelSettingsEntity(channelId, name))
        // Without any preference left, the entry would only clutter the list in the settings.
        if (changed.speed == null && changed.subtitles == null && changed.sponsorBlock == null) remove(channelId)
        else db.channelSettings().upsert(listOf(changed))
    }

    suspend fun remove(channelId: String) = db.channelSettings().delete(channelId)
}
