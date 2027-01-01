package io.github.heartsantor.mytube.data.backup

import androidx.room.withTransaction
import io.github.heartsantor.mytube.data.local.AppDatabase
import io.github.heartsantor.mytube.data.local.HiddenChannelEntity
import io.github.heartsantor.mytube.data.local.HistoryEntity
import io.github.heartsantor.mytube.data.local.PlaylistEntity
import io.github.heartsantor.mytube.data.local.PlaylistItemEntity
import io.github.heartsantor.mytube.data.local.SavedPlaylistEntity
import io.github.heartsantor.mytube.data.local.SearchEntity
import io.github.heartsantor.mytube.data.local.SubscriptionEntity
import io.github.heartsantor.mytube.data.local.VideoEntity
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.data.settings.SettingsStore
import io.github.heartsantor.mytube.model.YouTubeIds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.InputStream
import java.io.OutputStream

@Serializable
data class Backup(
    val version: Int = 1,
    val settings: Settings = Settings(),
    val videos: List<VideoEntity> = emptyList(),
    val history: List<HistoryEntity> = emptyList(),
    val subscriptions: List<SubscriptionEntity> = emptyList(),
    val playlists: List<PlaylistEntity> = emptyList(),
    val playlistItems: List<PlaylistItemEntity> = emptyList(),
    val savedPlaylists: List<SavedPlaylistEntity> = emptyList(),
    val searches: List<SearchEntity> = emptyList(),
    val hiddenChannels: List<HiddenChannelEntity> = emptyList(),
)

/** Writes the whole library to one JSON file and reads it back. */
class BackupManager(private val db: AppDatabase, private val settings: SettingsStore) {

    suspend fun export(out: OutputStream) = withContext(Dispatchers.IO) {
        val backup = db.withTransaction {
            val history = db.history().all()
            val items = db.playlists().allItems()
            val referenced = (history.map { it.videoId } + items.map { it.videoId }).toSet()
            Backup(
                settings = settings.current,
                videos = db.videos().all().filter { it.id in referenced },
                history = history,
                subscriptions = db.subscriptions().all(),
                playlists = db.playlists().all(),
                playlistItems = items,
                savedPlaylists = db.playlists().allSaved(),
                searches = db.searches().all(),
                hiddenChannels = db.hiddenChannels().all(),
            )
        }
        out.use { it.write(json.encodeToString(backup).toByteArray()) }
    }

    /** Merges the file into what is already there; nothing is deleted. */
    suspend fun restore(input: InputStream) = withContext(Dispatchers.IO) {
        val backup = json.decodeFromString<Backup>(input.use { it.readBytes().decodeToString() })
        require(backup.version <= Backup().version) { "Made by a newer version of the app" }
        db.withTransaction {
            db.videos().upsert(backup.videos)
            db.history().upsert(backup.history)
            db.subscriptions().upsert(backup.subscriptions)
            restorePlaylists(backup)
            db.playlists().save(backup.savedPlaylists)
            db.searches().upsert(backup.searches)
            db.hiddenChannels().upsert(backup.hiddenChannels)
        }
        settings.update { backup.settings }
    }

    /**
     * Playlist ids are only unique on one device, so lists are matched by name instead. Otherwise a
     * backup from another device could rename and mix up the playlists that are already here.
     */
    private suspend fun restorePlaylists(backup: Backup) {
        val dao = db.playlists()
        val existing = dao.all()
        backup.playlists.forEach { playlist ->
            val builtIn = playlist.id == PlaylistEntity.WATCH_LATER_ID || playlist.id == PlaylistEntity.FAVORITES_ID
            val target = when {
                builtIn -> playlist.id
                else -> existing.find { it.id > PlaylistEntity.FAVORITES_ID && it.name == playlist.name }?.id
                    ?: dao.create(playlist.copy(id = 0))
            }
            dao.append(target, backup.playlistItems.filter { it.playlistId == playlist.id }.sortedBy { it.position }.map { it.videoId })
        }
    }

    /** Returns how many channels the file held. */
    suspend fun importSubscriptions(input: InputStream): Int = withContext(Dispatchers.IO) {
        val channels = parseSubscriptions(input.use { it.readBytes().decodeToString() })
        db.subscriptions().insertMissing(channels)
        channels.size
    }

    companion object {
        private val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            encodeDefaults = true
        }

        /** Accepts the subscriptions.csv from Google Takeout and NewPipe's subscription export. */
        internal fun parseSubscriptions(text: String, now: Long = System.currentTimeMillis()): List<SubscriptionEntity> {
            val rows = if (text.trimStart().startsWith("{")) fromNewPipe(text) else fromTakeout(text)
            return rows.filter { (id, _) -> id.startsWith("UC") }
                .distinctBy { it.first }
                .map { (id, name) -> SubscriptionEntity(id, name, avatar = null, subscribedAt = now) }
        }

        private fun fromTakeout(csv: String): List<Pair<String, String>> = csv.lineSequence().mapNotNull { line ->
            // Channel id, channel URL, channel title. Only the title can contain commas.
            val columns = line.trim().split(',', limit = 3)
            if (columns.size < 3) null
            else columns[0] to columns[2].removeSurrounding("\"").replace("\"\"", "\"")
        }.toList()

        private fun fromNewPipe(text: String): List<Pair<String, String>> =
            json.parseToJsonElement(text).jsonObject["subscriptions"]?.jsonArray.orEmpty().mapNotNull {
                val entry = it.jsonObject
                val url = entry["url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val name = entry["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                YouTubeIds.channelIdFromUrl(url) to name
            }
    }
}
