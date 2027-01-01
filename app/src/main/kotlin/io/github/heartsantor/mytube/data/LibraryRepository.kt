package io.github.heartsantor.mytube.data

import io.github.heartsantor.mytube.data.local.AppDatabase
import io.github.heartsantor.mytube.data.local.FeedEntity
import io.github.heartsantor.mytube.data.local.HiddenChannelEntity
import io.github.heartsantor.mytube.data.local.HistoryEntity
import io.github.heartsantor.mytube.data.local.PlaylistEntity
import io.github.heartsantor.mytube.data.local.PlaylistSummary
import io.github.heartsantor.mytube.data.local.SavedPlaylistEntity
import io.github.heartsantor.mytube.data.local.SearchEntity
import io.github.heartsantor.mytube.data.local.SubscriptionEntity
import io.github.heartsantor.mytube.data.local.VideoEntity
import io.github.heartsantor.mytube.data.local.toEntity
import io.github.heartsantor.mytube.data.local.toModel
import io.github.heartsantor.mytube.data.remote.YouTubeRepository
import io.github.heartsantor.mytube.data.settings.SettingsStore
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.RemotePlaylist
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.VideoProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

data class WatchedVideo(val video: Video, val progress: VideoProgress, val watchedAt: Long)

/** Everything the user collects. It lives in the on-device database and nowhere else. */
class LibraryRepository(
    private val db: AppDatabase,
    private val youTube: YouTubeRepository,
    private val settings: SettingsStore,
    scope: CoroutineScope,
) {
    // History

    val progress: StateFlow<Map<String, VideoProgress>> = db.history().observeProgress()
        .map { rows -> rows.associate { it.videoId to VideoProgress(it.positionMs, it.durationMs) } }
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    fun history(query: String = ""): Flow<List<WatchedVideo>> = db.history().observe(query.trim())
        .map { rows -> rows.map { WatchedVideo(it.video.toModel(), it.progress, it.watchedAt) } }

    fun unfinished(limit: Int = 20): Flow<List<WatchedVideo>> = db.history().observeUnfinished(limit)
        .map { rows -> rows.map { WatchedVideo(it.video.toModel(), it.progress, it.watchedAt) } }

    suspend fun saveProgress(video: Video, positionMs: Long, durationMs: Long) {
        if (!settings.current.saveHistory) return
        db.videos().upsert(listOf(video.toEntity()))
        db.history().upsert(listOf(HistoryEntity(video.id, positionMs, durationMs, System.currentTimeMillis())))
    }

    /** Where to continue, or 0 when the video is new or was practically finished. */
    suspend fun resumePosition(videoId: String): Long {
        val entry = db.history().get(videoId) ?: return 0
        val finished = entry.durationMs > 0 && entry.positionMs > entry.durationMs * 0.95
        return if (finished) 0 else entry.positionMs
    }

    suspend fun removeFromHistory(videoId: String) = db.history().delete(videoId)

    suspend fun clearHistory() {
        db.history().clear()
        db.suggestions().clear()
        db.videos().deleteUnused()
    }

    // "For you": what YouTube lists next to the videos you watched, ranked on the device

    fun forYou(limit: Int = 60): Flow<List<Video>> =
        db.suggestions().observe(limit).map { rows -> rows.map(VideoEntity::toModel) }

    suspend fun learnFrom(related: List<Video>) {
        if (!settings.current.saveHistory) return
        val candidates = related.filter { !it.isLive && !it.isShort }.take(15)
        db.videos().upsert(candidates.map(Video::toEntity))
        db.suggestions().bump(candidates.map(Video::id), System.currentTimeMillis())
        db.suggestions().trim(keep = 400)
    }

    // Subscriptions

    val subscriptions: Flow<List<SubscriptionEntity>> = db.subscriptions().observeAll()

    fun isSubscribed(channelId: String): Flow<Boolean> = db.subscriptions().observeIsSubscribed(channelId)

    suspend fun subscribe(channel: Channel) = db.subscriptions().insertMissing(
        listOf(SubscriptionEntity(channel.id, channel.name, channel.avatar, System.currentTimeMillis())),
    )

    suspend fun unsubscribe(channelId: String) {
        db.subscriptions().delete(channelId)
        db.feed().deleteChannel(channelId)
    }

    suspend fun setGroup(channelId: String, group: String?) =
        db.subscriptions().setGroup(channelId, group?.trim()?.ifEmpty { null })

    fun feed(group: String?): Flow<List<Video>> =
        db.feed().observe(group).map { rows -> rows.map(VideoEntity::toModel) }

    /** Returns how many channels could not be refreshed. */
    suspend fun refreshFeed(onProgress: (done: Int, total: Int) -> Unit): Int = coroutineScope {
        val channels = db.subscriptions().all().map(SubscriptionEntity::toModel)
        val gate = Semaphore(FEED_PARALLELISM)
        val done = AtomicInteger()
        val now = System.currentTimeMillis()
        onProgress(0, channels.size)
        val failures = channels.map { channel ->
            async {
                gate.withPermit {
                    try {
                        val uploads = youTube.latestUploads(channel)
                        db.videos().upsert(uploads.map(Video::toEntity))
                        db.feed().insert(
                            uploads.mapIndexed { i, video ->
                                // Without a date, keep the channel's own order, newest first.
                                FeedEntity(video.id, channel.id, video.publishedAt ?: (now - i * 1000L))
                            },
                        )
                        0
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        1
                    } finally {
                        onProgress(done.incrementAndGet(), channels.size)
                    }
                }
            }
        }.awaitAll().sum()
        db.feed().deleteOlderThan(now - TimeUnit.DAYS.toMillis(FEED_KEEP_DAYS))
        failures
    }

    // Playlists

    val playlists: Flow<List<PlaylistSummary>> = db.playlists().observeSummaries()
    val savedPlaylists: Flow<List<RemotePlaylist>> =
        db.playlists().observeSaved().map { rows -> rows.map(SavedPlaylistEntity::toModel) }

    fun playlistVideos(id: Long): Flow<List<Video>> =
        db.playlists().observeVideos(id).map { rows -> rows.map(VideoEntity::toModel) }

    fun playlistsContaining(videoId: String): Flow<Set<Long>> =
        db.playlists().observeContaining(videoId).map(List<Long>::toSet)

    suspend fun createPlaylist(name: String): Long =
        db.playlists().create(PlaylistEntity(name = name.trim(), createdAt = System.currentTimeMillis()))

    suspend fun renamePlaylist(id: Long, name: String) = db.playlists().rename(id, name.trim())

    suspend fun deletePlaylist(id: Long) = db.playlists().delete(id)

    suspend fun addToPlaylist(id: Long, videos: List<Video>) {
        db.videos().upsert(videos.map(Video::toEntity))
        // Lists show the newest position first, so the first video has to be added last.
        db.playlists().append(id, videos.map(Video::id).asReversed())
    }

    suspend fun removeFromPlaylist(id: Long, videoId: String) = db.playlists().removeItem(id, videoId)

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
        if (settings.current.saveSearches) db.searches().observe(prefix.trim(), limit) else flowOf(emptyList())

    suspend fun rememberSearch(query: String) {
        if (settings.current.saveSearches) {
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
        const val FEED_PARALLELISM = 4
        const val FEED_KEEP_DAYS = 90L
    }
}
