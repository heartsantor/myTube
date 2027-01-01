package io.github.heartsantor.mytube.data.backup

import io.github.heartsantor.mytube.data.local.HistoryEntity
import io.github.heartsantor.mytube.data.local.PlaylistEntity
import io.github.heartsantor.mytube.data.local.PlaylistItemEntity
import io.github.heartsantor.mytube.data.local.SavedPlaylistEntity
import io.github.heartsantor.mytube.data.local.SearchEntity
import io.github.heartsantor.mytube.data.local.SubscriptionEntity
import io.github.heartsantor.mytube.data.local.VideoEntity
import io.github.heartsantor.mytube.data.local.joinGroups
import io.github.heartsantor.mytube.data.local.toEntity
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.YouTubeIds
import java.util.concurrent.TimeUnit

/** More would make the history page slow and is hardly ever looked at. */
const val MAX_IMPORTED_HISTORY = 5_000

/** Stands for the title of a video as long as only its id is known. The id follows. */
internal const val LINK_TITLE = "youtu.be/"

internal val VideoEntity.lacksTitle get() = title.startsWith(LINK_TITLE)

private val CHANNEL_ID = Regex("UC[A-Za-z0-9_-]{22}")

/** Collects what the formats of other apps have in common and turns it into a [Backup]. */
internal class Findings(private val now: Long) {
    /** For entries without a date: behind everything that was watched here lately. */
    val undated = now - TimeUnit.DAYS.toMillis(30)

    var source: ImportSource? = null

    /** Google's default form of the history, which cannot be read reliably. */
    var hasHtmlHistory = false

    /** Every entry, also those that are not kept. */
    var watched = 0
        private set

    private val channels = LinkedHashMap<String, SubscriptionEntity>()
    private val videos = HashMap<String, VideoEntity>()
    private val lists = LinkedHashMap<String, LinkedHashMap<String, Long>>()
    private val saved = LinkedHashMap<String, SavedPlaylistEntity>()
    private val history = HashMap<String, HistoryEntity>()
    private val searches = LinkedHashMap<String, SearchEntity>()

    /**
     * Can come several times for a channel, once for each [group].
     *
     * @param address the id of the channel or any link with the id in it
     */
    fun channel(address: String?, name: String?, avatar: String? = null, group: String? = null) {
        val id = channelId(address) ?: return
        val known = channels[id]
        channels[id] = SubscriptionEntity(
            id, name?.trim().orEmpty().ifEmpty { known?.name ?: id },
            avatar = avatar?.takeIf { it.startsWith("https://") } ?: known?.avatar,
            subscribedAt = now,
            groupNames = joinGroups(known?.groups.orEmpty() + listOfNotNull(group)),
        )
    }

    fun video(
        id: String,
        title: String? = null,
        channel: String? = null,
        channelName: String? = null,
        durationSec: Long = 0,
        publishedAt: Long? = null,
        avatar: String? = null,
        isShort: Boolean = false,
    ): VideoEntity = Video(
        id = id,
        title = title?.trim().orEmpty().ifEmpty { LINK_TITLE + id },
        channelId = channelId(channel).orEmpty(),
        channelName = channelName.orEmpty(),
        channelAvatar = avatar?.takeIf { it.startsWith("https://") },
        thumbnail = YouTubeIds.pictureUrl(id),
        durationSec = durationSec.coerceAtLeast(0),
        publishedAt = publishedAt,
        isShort = isShort,
    ).toEntity()

    fun listed(list: String, video: VideoEntity, addedAt: Long = 0) {
        remember(video)
        lists.getOrPut(list.trim()) { LinkedHashMap() }.putIfAbsent(video.id, addedAt)
    }

    /** Without a [positionMs] the video counts as watched to the end, because nothing says otherwise. */
    fun watched(video: VideoEntity, at: Long, positionMs: Long? = null, durationMs: Long = video.durationSec * 1000) {
        watched++
        val known = history[video.id]
        if (known != null && known.watchedAt >= at) return
        remember(video)
        // For a video of unknown length, 1 of 1 means finished as well.
        val length = durationMs.coerceAtLeast(1)
        history[video.id] = HistoryEntity(video.id, (positionMs ?: length).coerceIn(0, length), length, at)
        // Old files go back more than ten years. Now and then the oldest make room.
        if (history.size > 2 * MAX_IMPORTED_HISTORY) {
            keepNewest()
            val listed = lists.values.flatMapTo(HashSet()) { it.keys }
            videos.keys.retainAll { it in history || it in listed }
        }
    }

    fun savedPlaylist(id: String?, title: String?, thumbnail: String?, channelName: String?, videoCount: Long?) {
        if (id.isNullOrEmpty()) return
        saved[id] = SavedPlaylistEntity(id, title.orEmpty(), thumbnail, channelName.orEmpty(), videoCount ?: -1, now)
    }

    fun search(query: String?, at: Long) {
        if (!query.isNullOrBlank()) searches[query.trim()] = SearchEntity(query.trim(), at)
    }

    fun cleanTitles(clean: (String) -> String) =
        videos.entries.forEach { it.setValue(it.value.copy(title = clean(it.value.title).ifEmpty { LINK_TITLE + it.key })) }

    private fun remember(video: VideoEntity) {
        val known = videos[video.id]
        // A Takeout knows the titles of its playlists only from the history.
        if (known == null || known.lacksTitle) videos[video.id] = video
    }

    private fun keepNewest() {
        history.values.sortedByDescending { it.watchedAt }.drop(MAX_IMPORTED_HISTORY).forEach { history -= it.videoId }
    }

    fun toBackup(): Backup {
        keepNewest()
        var nextId = PlaylistEntity.FAVORITES_ID
        val playlists = lists.keys.map { PlaylistEntity(id = builtInPlaylist(it) ?: ++nextId, name = it, createdAt = now, usedAt = now) }
        return Backup(
            videos = videos.values.toList(),
            history = history.values.sortedByDescending { it.watchedAt },
            subscriptions = channels.values.toList(),
            playlists = playlists,
            playlistItems = playlists.zip(lists.values).flatMap { (playlist, items) ->
                // The highest position is shown first, and files begin with the first video.
                items.entries.mapIndexed { i, (id, addedAt) -> PlaylistItemEntity(playlist.id, id, (items.size - i).toLong(), addedAt) }
            },
            savedPlaylists = saved.values.toList(),
            searches = searches.values.toList(),
        ).withNeededVideos()
    }

    private fun channelId(address: String?) = CHANNEL_ID.find(address.orEmpty())?.value

    private fun builtInPlaylist(name: String): Long? = when (name.lowercase()) {
        "watch later" -> PlaylistEntity.WATCH_LATER_ID
        "favorites", "favourites" -> PlaylistEntity.FAVORITES_ID
        else -> null
    }
}
