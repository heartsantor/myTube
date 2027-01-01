package io.github.heartsantor.mytube.data.feed

import io.github.heartsantor.mytube.data.ContentFilter
import io.github.heartsantor.mytube.data.LibraryRepository
import io.github.heartsantor.mytube.data.remote.ResultPage
import io.github.heartsantor.mytube.data.remote.Topic
import io.github.heartsantor.mytube.data.remote.YouTubeRepository
import io.github.heartsantor.mytube.data.settings.SettingsStore
import io.github.heartsantor.mytube.model.MediaItemRef
import io.github.heartsantor.mytube.model.Video
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Makes the lists of Home. Which video comes when is decided here on the device; YouTube only gets asked about topics.
 *
 * @param findUploads looks for new videos of the subscribed channels, if that has not been done lately
 */
class Feeds(
    private val library: LibraryRepository,
    private val youTube: YouTubeRepository,
    private val settings: SettingsStore,
    private val filter: () -> ContentFilter,
    private val file: FeedFile,
    val findUploads: suspend () -> Unit,
) {
    /** The topic pages and with them all lists here depend on it. */
    val country get() = settings.current.contentCountry ?: Locale.getDefault().country

    /** True for somebody without any history or subscriptions, until the question was answered or skipped. */
    val asksForTopics: Flow<Boolean> =
        combine(settings.settings, library.historyIsEmpty, library.subscriptions) { settings, isEmpty, channels ->
            settings.favoriteTopics == null && isEmpty && channels.isEmpty()
        }.distinctUntilChanged()

    val pickedTopics get() = settings.current.favoriteTopics.orEmpty()

    /** What [pickedTopics] are from now on. Skipping the question is no change. */
    val topicChoice: Flow<List<Topic>> = settings.settings.map { it.favoriteTopics.orEmpty() }.distinctUntilChanged()

    suspend fun chooseTopics(topics: List<Topic>) = settings.update { it.copy(favoriteTopics = topics) }

    /** What somebody has written themselves, in the order of the pills. */
    val ownTopics: Flow<List<String>> = settings.settings.map { it.ownTopics }.distinctUntilChanged()

    suspend fun changeOwnTopics(change: (List<String>) -> List<String>) = settings.update { it.copy(ownTopics = change(it.ownTopics)) }

    /** The feed from the last time, without what has been watched to the end since then. */
    suspend fun last(): StoredFeed? = file.read()?.let { feed ->
        val finished = library.finished()
        feed.copy(videos = feed.videos.filter { it.id !in finished })
    }

    suspend fun keep(feed: StoredFeed) = file.write(feed)

    /** What is known about the person at the moment. */
    private class Known(
        /** The channel of each watched video. */
        val watched: Map<String, String>,
        val liked: List<Topic>,
        val subscribed: Set<String>,
        /** New videos of subscribed channels, the newest first. */
        val uploads: List<Video>,
        val suggestions: List<Video>,
    )

    private suspend fun known(): Known {
        val now = System.currentTimeMillis()
        return Known(
            watched = library.watchedChannels(),
            liked = likedTopics(),
            subscribed = library.subscriptions.first().mapTo(HashSet()) { it.channelId },
            // A stream that was found some time ago is over by now.
            uploads = library.feed(group = null).first().filter { !it.isLive || it.isNewerThan(hours = 6, now) },
            suggestions = library.forYou(MAX_SUGGESTIONS).first(),
        )
    }

    /**
     * Everything the person might like.
     *
     * @param shownBefore comes after everything else
     * @param continued the list to go on with
     */
    suspend fun forYou(
        shownBefore: List<Video> = emptyList(),
        continued: List<Video> = emptyList(),
    ): FeedBuilder = withContext(Dispatchers.Default) {
        // With something to look at, a better list is worth a few seconds.
        if (shownBefore.isNotEmpty()) withTimeoutOrNull(5.seconds) { findUploads() }
        val known = known()
        val now = System.currentTimeMillis()
        val (fresh, older) = known.uploads.filter { it.isNewerThan(hours = 21 * 24, now) }.partition { it.isNewerThan(hours = 48, now) }
        FeedBuilder(
            sources = listOf(FeedSource(4, fresh), FeedSource(3, known.suggestions), FeedSource(1, older)),
            liked = known.liked,
            firstPage = ::topic,
            allowed = { it.isOffered(known) },
            shownBefore = shownBefore.mapTo(HashSet(), Video::id),
            continued = continued,
        )
    }

    /** What came out in the last days, from subscribed channels and others. */
    suspend fun recentlyUploaded(): FeedBuilder = withContext(Dispatchers.Default) {
        val known = known()
        val now = System.currentTimeMillis()
        fun List<Video>.recent() = filter { it.isNewerThan(hours = 7 * 24, now) }
        FeedBuilder(
            sources = listOf(FeedSource(3, known.uploads.recent()), FeedSource(1, known.suggestions.recent())),
            liked = known.liked,
            firstPage = { youTube.newOn(it).onlyVideos() },
            allowed = { it.isOffered(known) },
        )
    }

    /** Only channels the person has never watched. */
    suspend fun newToYou(): FeedBuilder = withContext(Dispatchers.Default) {
        val known = known()
        val channels = known.subscribed + known.watched.values
        FeedBuilder(
            sources = listOf(FeedSource(1, known.suggestions)),
            liked = known.liked,
            firstPage = ::topic,
            allowed = { it.isOffered(known) && it.channelId !in channels },
        )
    }

    private fun Video.isOffered(known: Known) =
        !isShort && !isUpcoming && id !in known.watched && filter().allows(this)

    /** The newest or most watched videos on a topic. Live streams begin with those of subscribed channels. */
    suspend fun topic(topic: Topic): ResultPage<Video> {
        val page = youTube.topic(topic).onlyVideos()
        if (topic != Topic.LIVE) return page
        val subscribed = library.subscriptions.first().mapTo(HashSet()) { it.channelId }
        return page.map { videos -> videos.sortedByDescending { it.channelId in subscribed } }
    }

    /** One of the topics in the person's own words. */
    suspend fun topic(words: String): ResultPage<Video> = youTube.topic(words).onlyVideos()

    private fun ResultPage<MediaItemRef>.onlyVideos() = map { items -> items.filterIsInstance<Video>().filterNot(Video::isShort) }

    /** Topics somebody has picked or watches often, the most important one first. */
    suspend fun likedTopics(): List<Topic> = withContext(Dispatchers.Default) {
        likedTopics(pickedTopics, library.history(RECENTLY_WATCHED).first().map { it.video })
    }

    /** For a shelf between the videos: new ones of subscribed channels, then those that are popular in the country. */
    suspend fun shorts(): List<Video> {
        val now = System.currentTimeMillis()
        val progress = library.progress.value
        val own = library.feed(group = null).first().filter { it.isShort && it.isNewerThan(hours = 7 * 24, now) && it.id !in progress }
        val popular = try {
            youTube.firstShorts().items
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        return (own.take(OWN_SHORTS) + popular).distinctBy(Video::id).filter(filter()::allows).take(MAX_SHORTS)
    }

    private fun Video.isNewerThan(hours: Int, now: Long) = (publishedAt ?: 0) > now - TimeUnit.HOURS.toMillis(hours.toLong())

    private companion object {
        /** Enough to tell what somebody likes at present. */
        const val RECENTLY_WATCHED = 200
        const val MAX_SUGGESTIONS = 200
        const val OWN_SHORTS = 6
        const val MAX_SHORTS = 15
    }
}
