package io.github.heartsantor.mytube.data

import android.util.Log
import androidx.room.withTransaction
import io.github.heartsantor.mytube.data.backup.LINK_TITLE
import io.github.heartsantor.mytube.data.backup.TitleLookup
import io.github.heartsantor.mytube.data.local.AppDatabase
import io.github.heartsantor.mytube.data.local.Bell
import io.github.heartsantor.mytube.data.local.FeedEntity
import io.github.heartsantor.mytube.data.local.HiddenChannelEntity
import io.github.heartsantor.mytube.data.local.HistoryEntity
import io.github.heartsantor.mytube.data.local.HistoryRow
import io.github.heartsantor.mytube.data.local.PlaylistEntity
import io.github.heartsantor.mytube.data.local.PlaylistItemEntity
import io.github.heartsantor.mytube.data.local.PlaylistSort
import io.github.heartsantor.mytube.data.local.PlaylistSummary
import io.github.heartsantor.mytube.data.local.SavedPlaylistEntity
import io.github.heartsantor.mytube.data.local.SearchEntity
import io.github.heartsantor.mytube.data.local.SubscriptionEntity
import io.github.heartsantor.mytube.data.local.SuggestionEntity
import io.github.heartsantor.mytube.data.local.VideoEntity
import io.github.heartsantor.mytube.data.local.WatchTimeEntity
import io.github.heartsantor.mytube.data.local.joinGroups
import io.github.heartsantor.mytube.data.local.toModel
import io.github.heartsantor.mytube.data.remote.YouTubeRepository
import io.github.heartsantor.mytube.data.settings.SettingsStore
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.RemotePlaylist
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.VideoProgress
import io.github.heartsantor.mytube.model.isWatched
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

data class WatchedVideo(val video: Video, val progress: VideoProgress, val watchedAt: Long)

/** @param videos the details of those that may have been forgotten along with the history */
class DeletedHistory(
    val entries: List<HistoryEntity>,
    val times: List<WatchTimeEntity>,
    val suggestions: List<SuggestionEntity> = emptyList(),
    val videos: List<VideoEntity> = emptyList(),
) {
    val videoCount get() = (entries.map { it.videoId } + times.map { it.videoId }).distinct().size
}

/** Everything the user collects. It lives in the on-device database and nowhere else. */
class LibraryRepository(
    private val db: AppDatabase,
    private val youTube: YouTubeRepository,
    private val settings: SettingsStore,
    scope: CoroutineScope,
) {
    // History

    /** The video that plays right now. */
    private val playing = MutableStateFlow<String?>(null)

    /** How far each video has been watched. The position of the one that plays follows when it is paused. */
    val progress: StateFlow<Map<String, VideoProgress>> = db.history().observeProgress()
        .calm { row, id -> if (row.videoId == id) row.copy(positionMs = 0, watchedAt = 0) else row }
        .map { rows -> rows.associate { it.videoId to VideoProgress(it.positionMs, it.durationMs) } }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    /** Each video once, the one watched last comes first. @param limit -1 for everything */
    fun history(limit: Int = -1): Flow<List<WatchedVideo>> = db.history().observe(limit).toWatched()

    /**
     * Newest first. Videos watched on several days are in it for each of them, and may be twice on one.
     *
     * @param limit -1 for everything
     */
    fun historyByDay(limit: Int = -1): Flow<List<WatchedVideo>> = db.history().observeDays(limit).toWatched()

    fun unfinished(limit: Int = 20): Flow<List<WatchedVideo>> = db.history().observeUnfinished(limit).toWatched()

    /** Ids of all videos that were watched to the end. */
    suspend fun finished(): Set<String> = db.history().finished().toHashSet()

    val historyIsEmpty: Flow<Boolean> = db.history().observeIsEmpty().distinctUntilChanged()

    private fun Flow<List<HistoryRow>>.toWatched(): Flow<List<WatchedVideo>> =
        calm { row, id -> if (row.video.id == id) row.copy(positionMs = 0, watchedAt = 0) else row }
            .map { rows -> rows.map { WatchedVideo(it.video.toModel(), it.progress, it.watchedAt) } }
            .flowOn(Dispatchers.Default)

    /**
     * Holds back changes that only concern the position of the running video. Otherwise every list on the
     * screen would be built again every few seconds.
     *
     * @param withoutPosition leaves out the position if the row belongs to the video with this id
     */
    private fun <T> Flow<List<T>>.calm(withoutPosition: (T, String?) -> T): Flow<List<T>> =
        combine(playing, ::Pair)
            .distinctUntilChanged { (oldRows, oldId), (rows, id) ->
                oldId == id && oldRows.size == rows.size &&
                    rows.indices.all { withoutPosition(oldRows[it], id) == withoutPosition(rows[it], id) }
            }
            .map { (rows, _) -> rows }

    fun setPlaying(videoId: String?) {
        playing.value = videoId
    }

    /**
     * @param first the video has just been started, so its details are stored as well
     * @return false if nothing is to be remembered at the moment, or the video was deleted from the history since it started
     */
    suspend fun saveProgress(video: Video, positionMs: Long, durationMs: Long, first: Boolean): Boolean {
        if (!settings.savesHistory) return false
        val now = System.currentTimeMillis()
        if (!first) return db.history().setPosition(video.id, positionMs, durationMs, now) > 0
        db.withTransaction {
            db.videos().save(listOf(video))
            db.history().upsert(listOf(HistoryEntity(video.id, positionMs, durationMs, now)))
        }
        return true
    }

    /** Where to continue, or 0 when the video is new or was practically finished. */
    suspend fun resumePosition(videoId: String): Long {
        val entry = db.history().get(videoId) ?: return 0
        return if (VideoProgress(entry.positionMs, entry.durationMs).isWatched) 0 else entry.positionMs
    }

    /** Where [watched] goes on. With 0 it leaves "Continue watching", but it stays in the history. */
    suspend fun setPosition(watched: WatchedVideo, positionMs: Long) {
        db.history().setPosition(watched.video.id, positionMs, watched.progress.durationMs, watched.watchedAt)
    }

    /** Returns what was there, for [restoreHistory]. */
    suspend fun removeFromHistory(vararg videoIds: String): DeletedHistory = db.withTransaction {
        DeletedHistory(videoIds.mapNotNull { db.history().get(it) }, videoIds.flatMap { db.watchTime().get(it) }).also {
            videoIds.forEach { id ->
                db.history().delete(id)
                db.watchTime().delete(id)
            }
        }
    }

    suspend fun restoreHistory(deleted: DeletedHistory) = db.withTransaction {
        db.videos().upsert(deleted.videos)
        db.history().upsert(deleted.entries)
        db.watchTime().upsert(deleted.times)
        db.suggestions().upsert(deleted.suggestions)
    }

    /** The channel of each watched video. */
    suspend fun watchedChannels(): Map<String, String> = db.history().channels()

    suspend fun clearHistory() {
        // Home makes a new list as soon as the history is empty, so what was learned from it goes first.
        db.suggestions().clear()
        db.history().clear()
        db.watchTime().clear()
        db.videos().deleteUnused()
    }

    /** Forgets what was watched from one moment until just before another. Returns what was there, for [restoreHistory]. */
    suspend fun clearHistoryBetween(from: Long, until: Long): DeletedHistory = db.withTransaction {
        DeletedHistory(
            db.history().between(from, until), db.watchTime().between(from, until),
            db.suggestions().between(from, until), db.videos().rememberedBetween(from, until),
        ).also {
            db.suggestions().deleteBetween(from, until)
            db.history().deleteBetween(from, until)
            db.watchTime().deleteBetween(from, until)
            db.videos().deleteUnused()
        }
    }

    /** Applies "delete automatically after…". @param days 0 keeps everything */
    suspend fun deleteOldHistory(days: Int = settings.current.keepHistoryDays) {
        if (days <= 0) return
        val before = daysAgo(days)
        db.withTransaction {
            db.suggestions().deleteOlderThan(before)
            db.history().deleteOlderThan(before)
            db.watchTime().deleteOlderThan(before)
        }
    }

    /** How many videos [deleteOldHistory] would take out. */
    suspend fun countOlderThan(days: Int): Int = db.history().countOlderThan(daysAgo(days))

    private fun daysAgo(days: Int) = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(days.toLong())

    /** Old uploads and suggestions leave the details of their videos behind. Only for the start, because undoing something may need them. */
    suspend fun deleteUnusedVideos() = db.videos().deleteUnused()

    // "For you": what YouTube lists next to the videos you watched, ranked on the device

    fun forYou(limit: Int = 60): Flow<List<Video>> =
        db.suggestions().observe(limit).map { rows -> rows.map(VideoEntity::toModel) }

    suspend fun learnFrom(related: List<Video>) {
        if (!settings.savesHistory) return
        val candidates = related.filter { !it.isLive && !it.isShort }.take(15)
        db.withTransaction {
            db.videos().save(candidates)
            db.suggestions().bump(candidates.map(Video::id), System.currentTimeMillis())
            db.suggestions().trim(keep = 400)
        }
    }

    /** Adds title and channel to a video of which only the address is known, and the address as a title if there is no answer. */
    suspend fun describe(video: Video): Video {
        db.videos().get(listOf(video.id)).firstOrNull()?.let { return it.toModel() }
        val info = try {
            withTimeoutOrNull(5.seconds) { youTube.embedding(video.id) }?.takeIf { it.responseCode() == 200 }?.let { TitleLookup.parse(it.responseBody()) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        return video.copy(title = info?.title ?: (LINK_TITLE + video.id), channelName = info?.channelName.orEmpty())
    }

    // Subscriptions

    val subscriptions: Flow<List<SubscriptionEntity>> = db.subscriptions().observeAll()

    suspend fun subscribe(channel: Channel) = db.subscriptions().insertMissing(
        listOf(SubscriptionEntity(channel.id, channel.name, channel.avatar, System.currentTimeMillis())),
    )

    /** The stored uploads stay until they are old. Nobody sees them, and [resubscribe] brings them back at once. */
    suspend fun unsubscribe(channelId: String) = db.subscriptions().delete(channelId)

    suspend fun resubscribe(subscription: SubscriptionEntity) = db.subscriptions().insertMissing(listOf(subscription))

    fun subscription(channelId: String): Flow<SubscriptionEntity?> = db.subscriptions().observe(channelId)

    suspend fun setBell(channelId: String, bell: Bell) = db.subscriptions().setBell(channelId, bell)

    /** Ends the "new videos" mark of a channel. */
    suspend fun markVisited(channelId: String) = db.subscriptions().setVisited(channelId, System.currentTimeMillis())

    /** Imported subscriptions have no picture until a page of the channel brings it along, and channels change theirs. */
    suspend fun addPicture(channel: Channel) {
        val picture = channel.avatar ?: return
        db.subscriptions().setAvatar(channel.id, picture)
        db.videos().addAvatar(channel.id, picture)
    }

    /** When each subscribed channel last uploaded something. */
    val newestUploads: Flow<Map<String, Long>> =
        db.feed().observeNewest().map { rows -> rows.associate { it.channelId to it.publishedAt } }

    /** A channel can be in several groups. */
    suspend fun changeGroups(channelIds: Collection<String>, change: (List<String>) -> List<String>) = db.withTransaction {
        db.subscriptions().all().filter { it.channelId in channelIds }.forEach {
            db.subscriptions().setGroups(it.channelId, joinGroups(change(it.groups)))
        }
    }

    /** Puts [channels] back into the groups they were in. */
    suspend fun restoreGroups(channels: List<SubscriptionEntity>) = db.withTransaction {
        channels.forEach { db.subscriptions().setGroups(it.channelId, it.groupNames) }
    }

    /** Newest uploads of all channels, of one [group] or of one channel. */
    fun feed(group: String? = null, channelId: String? = null): Flow<List<Video>> =
        db.feed().observe(group, channelId).map { rows -> rows.map(VideoEntity::toModel) }

    /**
     * Returns how many channels could not be refreshed.
     *
     * @param onlyNotifying leaves out channels whose bell is off
     * @param onNew gets the videos that were not known before
     */
    suspend fun refreshFeed(
        onlyNotifying: Boolean = false,
        onNew: suspend (SubscriptionEntity, List<Video>) -> Unit = { _, _ -> },
        onFailure: (Exception) -> Unit = {},
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Int = coroutineScope {
        val channels = db.subscriptions().all().filter { it.rings || !onlyNotifying }
        val places = Semaphore(FEED_PARALLELISM)
        val done = AtomicInteger()
        val answered = ConcurrentHashMap.newKeySet<String>()
        val now = System.currentTimeMillis()
        // Stored together at the end, because every change makes the lists on the screen read everything again.
        val known = ConcurrentLinkedQueue<Video>()
        onProgress(0, channels.size)
        val failures = channels.map { channel ->
            async {
                places.withPermit {
                    try {
                        // If nobody has answered so far, the others will not either.
                        if (answered.isEmpty() && done.get() >= GIVE_UP_AFTER) return@withPermit 1
                        val running = db.videos().running(channel.channelId).toSet()
                        val uploads = worthKeeping(youTube.latestUploads(channel.toModel(), running), now)
                        answered += channel.channelId
                        if (running.isNotEmpty()) db.videos().endStreams(channel.channelId, uploads.filter { it.isLive }.map { it.id })
                        val stored = db.feed().videoIds(channel.channelId).toSet()
                        val (old, new) = uploads.partition { it.id in stored }
                        known += old
                        if (new.isNotEmpty()) onNew(channel, storeUploads(channel, new, now))
                        0
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        onFailure(e)
                        1
                    } finally {
                        onProgress(done.incrementAndGet(), channels.size)
                    }
                }
            }
        }.awaitAll().sum()
        db.videos().save(known.toList())
        val withoutDurations = db.feed().withoutDurations(now).withIndex().associate { (i, channelId) -> channelId to i }
        channels.filter { it.channelId in answered && (it.channelId in withoutDurations || it.avatar == null) }
            .sortedBy { withoutDurations[it.channelId] ?: Int.MAX_VALUE }
            .map { channel -> async { places.withPermit { readPage(channel, now, onNew) } } }
            .awaitAll()
        db.feed().followPlans(now)
        db.feed().deleteOlderThan(now - FEED_KEEP_MS)
        failures
    }

    /**
     * Adds what the small feed of a channel does not know: durations, planned videos and the picture. Only a few
     * of these large pages are loaded in an hour, so most channels have to wait for a later check after an import.
     */
    private suspend fun readPage(channel: SubscriptionEntity, now: Long, onNew: suspend (SubscriptionEntity, List<Video>) -> Unit) {
        try {
            val page = youTube.uploadsPage(channel.toModel()) ?: return
            addPicture(channel.toModel().copy(avatar = page.picture))
            val new = storeUploads(channel, worthKeeping(page.videos, now), now)
            db.videos().giveUpDurations(channel.channelId, now)
            if (new.isNotEmpty()) onNew(channel, new)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.i("LibraryRepository", "No page for ${channel.channelId}", e)
        }
    }

    /** Returns those that were not known before. */
    private suspend fun storeUploads(channel: SubscriptionEntity, uploads: List<Video>, now: Long): List<Video> = db.withTransaction {
        // A stream counts from the moment it was found, because the channel only tells when it was announced.
        db.videos().save(uploads.map { if (it.isLive) it.copy(publishedAt = it.publishedAt ?: now) else it })
        val added = db.feed().insert(
            uploads.mapIndexed { i, video ->
                // Without a date, keep the channel's own order, newest first.
                FeedEntity(video.id, channel.channelId, video.publishedAt ?: (now - i * 1000L))
            },
        )
        uploads.filterIndexed { i, _ -> added[i] != -1L }
    }

    // Playlists

    val playlists: Flow<List<PlaylistSummary>> = db.playlists().observeSummaries()
    val savedPlaylists: Flow<List<RemotePlaylist>> =
        db.playlists().observeSaved().map { rows -> rows.map(SavedPlaylistEntity::toModel) }

    fun playlistVideos(id: Long): Flow<List<Video>> =
        db.playlists().observeVideos(id).map { rows -> rows.map(VideoEntity::toModel) }

    /** When each video came into the list. */
    fun playlistItems(id: Long): Flow<List<PlaylistItemEntity>> = db.playlists().observeItems(id)

    suspend fun setPlaylistSort(id: Long, sort: PlaylistSort) = db.playlists().setSort(id, sort)

    /** @param videoIds in the order they should be shown */
    suspend fun reorderPlaylist(id: Long, videoIds: List<String>) = db.playlists().reorder(id, videoIds)

    fun playlistsContaining(videoId: String): Flow<Set<Long>> =
        db.playlists().observeContaining(videoId).map(List<Long>::toSet)

    suspend fun createPlaylist(name: String): Long =
        db.playlists().create(PlaylistEntity(name = name.trim(), createdAt = System.currentTimeMillis()))

    /** Where a video goes with one tap. Before any list was used, that is "Watch later". */
    val lastUsedPlaylist: Flow<PlaylistSummary?> = playlists.map(::lastUsed)

    /** Returns the list [video] is on now, or null when it was there before. */
    suspend fun saveToLastUsed(video: Video): PlaylistSummary? {
        val playlist = lastUsedPlaylist.first() ?: return null
        if (db.playlists().item(playlist.id, video.id) != null) return null
        addToPlaylist(playlist.id, listOf(video))
        return playlist
    }

    suspend fun describePlaylist(id: Long, name: String, description: String) = db.playlists().describe(id, name.trim(), description.trim())

    /** @param videoId null for the picture of whatever comes first */
    suspend fun setPlaylistCover(id: Long, videoId: String?) = db.playlists().setCover(id, videoId)

    suspend fun deletePlaylist(id: Long) = db.playlists().delete(id)

    suspend fun addToPlaylist(id: Long, videos: List<Video>) = db.withTransaction {
        db.videos().save(videos)
        // Lists show the newest position first, so the first video has to be added last.
        db.playlists().append(id, videos.map(Video::id).asReversed(), System.currentTimeMillis())
    }

    /** Returns what was there, for [restoreToPlaylist]. */
    suspend fun removeFromPlaylist(id: Long, vararg videoIds: String): List<PlaylistItemEntity> = db.withTransaction {
        videoIds.mapNotNull { db.playlists().item(id, it) }.also {
            videoIds.forEach { db.playlists().removeItem(id, it) }
        }
    }

    suspend fun restoreToPlaylist(items: List<PlaylistItemEntity>) = db.playlists().insertItems(items)

    fun isPlaylistSaved(id: String): Flow<Boolean> = db.playlists().observeIsSaved(id)

    suspend fun setPlaylistSaved(playlist: RemotePlaylist, saved: Boolean) {
        if (!saved) return db.playlists().unsave(playlist.id)
        db.playlists().save(
            listOf(
                SavedPlaylistEntity(
                    playlist.id, playlist.title, playlist.thumbnail, playlist.channelName,
                    playlist.videoCount, System.currentTimeMillis(),
                ),
            ),
        )
    }

    // Searches

    fun recentSearches(prefix: String, limit: Int = 12): Flow<List<String>> =
        if (settings.savesSearches) db.searches().observe(prefix.trim(), limit) else flowOf(emptyList())

    suspend fun rememberSearch(query: String) {
        if (settings.savesSearches) {
            db.searches().upsert(listOf(SearchEntity(query.trim(), System.currentTimeMillis())))
        }
    }

    suspend fun forgetSearch(query: String) = db.searches().delete(query)

    suspend fun clearSearches() = db.searches().clear()

    // Hidden channels

    val hiddenChannels: StateFlow<List<HiddenChannelEntity>> =
        db.hiddenChannels().observeAll().stateIn(scope, SharingStarted.Eagerly, emptyList())

    suspend fun hideChannel(id: String, name: String) =
        db.hiddenChannels().upsert(listOf(HiddenChannelEntity(id, name, System.currentTimeMillis())))

    suspend fun unhideChannel(id: String) = db.hiddenChannels().delete(id)

    private companion object {
        /** Enough to be quick, few enough not to look like a flood of requests. */
        const val GIVE_UP_AFTER = 6
        const val FEED_PARALLELISM = 4
    }
}

internal fun lastUsed(playlists: List<PlaylistSummary>): PlaylistSummary? =
    playlists.filter { it.usedAt > 0 }.maxByOrNull { it.usedAt } ?: playlists.find { it.id == PlaylistEntity.WATCH_LATER_ID }

private val FEED_KEEP_MS = TimeUnit.DAYS.toMillis(90)

/**
 * Leaves out uploads that are too old for the feed, or they would be new again with every check. Only the
 * newest one stays in any case: it shows how long the channel has been silent.
 */
internal fun worthKeeping(uploads: List<Video>, now: Long): List<Video> {
    val newest = uploads.maxByOrNull { it.publishedAt ?: now }
    return uploads.filter { it === newest || (it.publishedAt ?: now) >= now - FEED_KEEP_MS }
}
