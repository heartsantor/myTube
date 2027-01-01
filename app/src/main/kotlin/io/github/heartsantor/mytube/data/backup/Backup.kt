package io.github.heartsantor.mytube.data.backup

import io.github.heartsantor.mytube.data.local.ChannelSettingsEntity
import io.github.heartsantor.mytube.data.local.HiddenChannelEntity
import io.github.heartsantor.mytube.data.local.HistoryEntity
import io.github.heartsantor.mytube.data.local.MomentEntity
import io.github.heartsantor.mytube.data.local.NotInterestedEntity
import io.github.heartsantor.mytube.data.local.PlaylistEntity
import io.github.heartsantor.mytube.data.local.PlaylistItemEntity
import io.github.heartsantor.mytube.data.local.RatingEntity
import io.github.heartsantor.mytube.data.local.SavedPlaylistEntity
import io.github.heartsantor.mytube.data.local.SearchEntity
import io.github.heartsantor.mytube.data.local.SubscriptionEntity
import io.github.heartsantor.mytube.data.local.SuggestionEntity
import io.github.heartsantor.mytube.data.local.VideoEntity
import io.github.heartsantor.mytube.data.local.WatchTimeEntity
import io.github.heartsantor.mytube.data.local.joinGroups
import io.github.heartsantor.mytube.data.settings.Settings
import java.io.InputStream
import java.io.OutputStream
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream

/** What can be restored on its own. */
enum class BackupPart { SUBSCRIPTIONS, PLAYLISTS, HISTORY, RATINGS, MOMENTS, HIDDEN, SEARCHES, SETTINGS }

/**
 * Everything the user has collected, as it is written to a file. What is imported from other apps
 * takes this form too, so there is only one way into the database.
 */
@Serializable
data class Backup(
    val version: Int = VERSION,
    val createdAt: Long = 0,
    val settings: Settings? = null,
    val videos: List<VideoEntity> = emptyList(),
    val history: List<HistoryEntity> = emptyList(),
    val subscriptions: List<SubscriptionEntity> = emptyList(),
    val playlists: List<PlaylistEntity> = emptyList(),
    val playlistItems: List<PlaylistItemEntity> = emptyList(),
    val savedPlaylists: List<SavedPlaylistEntity> = emptyList(),
    val searches: List<SearchEntity> = emptyList(),
    val hiddenChannels: List<HiddenChannelEntity> = emptyList(),
    val ratings: List<RatingEntity> = emptyList(),
    val watchTime: List<WatchTimeEntity> = emptyList(),
    val channelSettings: List<ChannelSettingsEntity> = emptyList(),
    val notInterested: List<NotInterestedEntity> = emptyList(),
    val moments: List<MomentEntity> = emptyList(),
    val suggestions: List<SuggestionEntity> = emptyList(),
) {
    /** How many things of one kind there are, as a user would count them. */
    fun count(part: BackupPart): Int = when (part) {
        BackupPart.SUBSCRIPTIONS -> subscriptions.size
        // The two built-in lists always exist, so they only count with something in them.
        BackupPart.PLAYLISTS -> savedPlaylists.size +
            (playlists.filterNot { it.isBuiltIn }.map { it.id } + playlistItems.map { it.playlistId }).distinct().size
        BackupPart.HISTORY -> history.size
        BackupPart.RATINGS -> ratings.size
        BackupPart.MOMENTS -> moments.size
        BackupPart.HIDDEN -> hiddenChannels.size + notInterested.size
        BackupPart.SEARCHES -> searches.size
        BackupPart.SETTINGS -> if (settings == null && channelSettings.isEmpty()) 0 else 1
    }

    /** The same without the parts that are not wanted. */
    fun only(parts: Set<BackupPart>): Backup {
        fun <T> List<T>.ifWanted(part: BackupPart) = if (part in parts) this else emptyList()
        return copy(
            settings = settings.takeIf { BackupPart.SETTINGS in parts },
            history = history.ifWanted(BackupPart.HISTORY),
            subscriptions = subscriptions.ifWanted(BackupPart.SUBSCRIPTIONS),
            playlists = playlists.ifWanted(BackupPart.PLAYLISTS),
            playlistItems = playlistItems.ifWanted(BackupPart.PLAYLISTS),
            savedPlaylists = savedPlaylists.ifWanted(BackupPart.PLAYLISTS),
            searches = searches.ifWanted(BackupPart.SEARCHES),
            hiddenChannels = hiddenChannels.ifWanted(BackupPart.HIDDEN),
            ratings = ratings.ifWanted(BackupPart.RATINGS),
            watchTime = watchTime.ifWanted(BackupPart.HISTORY),
            channelSettings = channelSettings.ifWanted(BackupPart.SETTINGS),
            notInterested = notInterested.ifWanted(BackupPart.HIDDEN),
            moments = moments.ifWanted(BackupPart.MOMENTS),
            // They come from what was watched.
            suggestions = suggestions.ifWanted(BackupPart.HISTORY),
        ).withNeededVideos()
    }

    /** Leaves out what was watched before that moment. */
    fun watchedSince(time: Long) = copy(
        history = history.filter { it.watchedAt >= time },
        watchTime = watchTime.filter { it.lastAt >= time },
        suggestions = suggestions.filter { it.updatedAt >= time },
    ).withNeededVideos()

    /** Leaves out the details of videos that nothing in here refers to. */
    fun withNeededVideos(): Backup {
        val needed = HashSet<String>()
        history.mapTo(needed) { it.videoId }
        playlistItems.mapTo(needed) { it.videoId }
        ratings.mapTo(needed) { it.videoId }
        moments.mapTo(needed) { it.videoId }
        watchTime.mapTo(needed) { it.videoId }
        suggestions.mapTo(needed) { it.videoId }
        return copy(videos = videos.filter { it.id in needed })
    }

    /**
     * What both hold together. Nothing that is here gets lost: of two entries for the same thing the
     * newer one stays, and what only [file] knows is added. Only the settings are taken over as a whole.
     */
    operator fun plus(file: Backup): Backup {
        val lists = mergePlaylists(file)
        return copy(
            settings = file.settings?.let { new ->
                // Hidden words are a collection too.
                new.copy(blockedWords = (settings?.blockedWords.orEmpty() + new.blockedWords).distinctBy { it.lowercase() })
            } ?: settings,
            // Details that are already here are newer, unless a title was never found.
            videos = videos.merge(file.videos, { it.id }) { mine, other -> if (mine.lacksTitle) other else mine },
            history = history.merge(file.history, { it.videoId }, ::later),
            subscriptions = subscriptions.merge(file.subscriptions, { it.channelId }) { mine, other ->
                mine.copy(
                    avatar = mine.avatar ?: other.avatar,
                    groupNames = joinGroups(mine.groups + other.groups),
                    bell = maxOf(mine.bell, other.bell),
                    visitedAt = maxOf(mine.visitedAt, other.visitedAt),
                )
            },
            playlists = lists.playlists,
            playlistItems = lists.playlistItems,
            savedPlaylists = savedPlaylists.merge(file.savedPlaylists, { it.id }) { mine, _ -> mine },
            searches = searches.merge(file.searches, { it.query }) { mine, other -> maxOf(mine, other, compareBy { it.searchedAt }) },
            hiddenChannels = hiddenChannels.merge(file.hiddenChannels, { it.channelId }) { mine, _ -> mine },
            ratings = ratings.merge(file.ratings, { it.videoId }) { mine, other -> maxOf(mine, other, compareBy { it.ratedAt }) },
            // Adding them up would count the same minutes twice when a backup is restored again.
            watchTime = watchTime.merge(file.watchTime, { it.day to it.videoId }) { mine, other -> maxOf(mine, other, compareBy { it.watchedMs }) },
            channelSettings = channelSettings.merge(file.channelSettings, { it.channelId }) { mine, _ -> mine },
            notInterested = notInterested.merge(file.notInterested, { it.videoId }) { mine, _ -> mine },
            // Their ids are only unique on one device; 0 lets the database choose a new one.
            moments = moments.merge(file.moments.map { it.copy(id = 0) }, { it.videoId to it.positionMs }) { mine, _ -> mine },
            suggestions = suggestions.merge(file.suggestions, { it.videoId }) { mine, other -> maxOf(mine, other, compareBy { it.score }) },
        )
    }

    /**
     * Ids of playlists are only unique on one device, so lists are matched by name. Otherwise a backup
     * from another device could mix up the playlists that are already here.
     */
    private fun mergePlaylists(file: Backup): Backup {
        val lists = playlists.associateByTo(LinkedHashMap()) { it.id }
        val items = playlistItems.toMutableList()
        val fileItems = file.playlistItems.groupBy { it.playlistId }
        // Several lists can have the same name, so each one here stands for only one in the file.
        val free = playlists.filterNot { it.isBuiltIn }.toMutableList()
        fun take(fits: (PlaylistEntity) -> Boolean) = free.find(fits)?.also { free -= it }
        val sameDevice = file.playlists.associateWith { list -> take { it.id == list.id && it.name == list.name } }
        file.playlists.forEach { list ->
            val target = when {
                list.isBuiltIn -> lists[list.id] ?: list
                else -> sameDevice[list] ?: take { it.name == list.name }
                    ?: list.copy(id = maxOf(lists.keys.maxOrNull() ?: 0, PlaylistEntity.FAVORITES_ID) + 1)
            }
            val present = items.filter { it.playlistId == target.id }
            val ids = present.mapTo(HashSet()) { it.videoId }
            var position = present.maxOfOrNull { it.position } ?: 0
            val added = fileItems[list.id].orEmpty().sortedBy { it.position }.filter { ids.add(it.videoId) }
            added.forEach { items += it.copy(playlistId = target.id, position = ++position) }
            lists[target.id] = target.copy(
                usedAt = if (added.isEmpty()) target.usedAt else maxOf(target.usedAt, list.usedAt),
                description = target.description.ifEmpty { list.description },
                cover = target.cover ?: list.cover,
            )
        }
        return copy(playlists = lists.values.toList(), playlistItems = items)
    }

    /** What is in here but not, or not in the same way, in [other]. */
    operator fun minus(other: Backup) = Backup(
        settings = settings.takeIf { it != other.settings },
        videos = videos - other.videos.toSet(),
        history = history - other.history.toSet(),
        subscriptions = subscriptions - other.subscriptions.toSet(),
        playlists = playlists - other.playlists.toSet(),
        playlistItems = playlistItems - other.playlistItems.toSet(),
        savedPlaylists = savedPlaylists - other.savedPlaylists.toSet(),
        searches = searches - other.searches.toSet(),
        hiddenChannels = hiddenChannels - other.hiddenChannels.toSet(),
        ratings = ratings - other.ratings.toSet(),
        watchTime = watchTime - other.watchTime.toSet(),
        channelSettings = channelSettings - other.channelSettings.toSet(),
        notInterested = notInterested - other.notInterested.toSet(),
        moments = moments - other.moments.toSet(),
        suggestions = suggestions - other.suggestions.toSet(),
    )

    @OptIn(ExperimentalSerializationApi::class)
    companion object {
        /** Goes up when older versions of the app would misread a file. */
        const val VERSION = 2

        private val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            encodeDefaults = true
        }

        fun read(input: InputStream): Backup = json.decodeFromStream(input)

        fun write(backup: Backup, out: OutputStream) = json.encodeToStream(backup, out)

        private val PlaylistEntity.isBuiltIn get() = id == PlaylistEntity.WATCH_LATER_ID || id == PlaylistEntity.FAVORITES_ID

        /** Google does not tell how far a video was watched. What the other entry knows about that still counts. */
        private fun later(mine: HistoryEntity, other: HistoryEntity): HistoryEntity {
            val (new, old) = if (mine.watchedAt >= other.watchedAt) mine to other else other to mine
            return if (new.durationMs <= 1 && old.durationMs > 1) old.copy(watchedAt = new.watchedAt) else new
        }

        private fun <T, K> List<T>.merge(other: List<T>, key: (T) -> K, pick: (mine: T, other: T) -> T): List<T> {
            val result = associateByTo(LinkedHashMap(), key)
            other.forEach { item ->
                val mine = result[key(item)]
                result[key(item)] = if (mine == null) item else pick(mine, item)
            }
            return result.values.toList()
        }
    }
}
