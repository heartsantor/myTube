package io.github.heartsantor.mytube.data.feed

import io.github.heartsantor.mytube.data.remote.ResultPage
import io.github.heartsantor.mytube.data.remote.Topic
import io.github.heartsantor.mytube.data.remote.mixed
import io.github.heartsantor.mytube.model.Video
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/**
 * One feed that goes on as long as somebody scrolls: [sources] from the device, mixed with what YouTube has on the topics.
 * The topics are asked one after the other and only when their videos are running out.
 *
 * @param liked topics the person cares about, the most important one first
 * @param firstPage loads the beginning of a topic
 * @param shownBefore was on the screen a short while ago and comes after everything else
 * @param continued the list this feed is the end of
 */
class FeedBuilder(
    sources: List<FeedSource>,
    val liked: List<Topic>,
    private val firstPage: suspend (Topic) -> ResultPage<Video>,
    private val allowed: (Video) -> Boolean,
    private val shownBefore: Set<String> = emptySet(),
    continued: List<Video> = emptyList(),
) {
    private val sources = sources.map { FeedSource(it.weight, usable(it.videos)) }
    private val list = continued.toMutableList()
    private val plan = topicPlan(liked)
    private var step = 0
    private var fromTopics = emptyList<Video>()

    /** How each topic goes on. Null for one that has nothing more. */
    private val following = HashMap<Topic, (suspend () -> ResultPage<Video>)?>()

    /** What can be shown without asking anybody. */
    suspend fun fromDevice(): List<Video> = withContext(Dispatchers.Default) { take() }

    /** Gets videos on the next topics. Throws when there is no answer at all. */
    suspend fun load() = coroutineScope {
        val answers = nextTopics().map { topic ->
            async {
                try {
                    val page = following[topic]?.invoke() ?: firstPage(topic)
                    topic to Result.success(page)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    topic to Result.failure(e)
                }
            }
        }.awaitAll()
        val pages = answers.mapNotNull { (topic, answer) ->
            answer.getOrNull()?.also { following[topic] = it.next }?.items
        }
        if (pages.isEmpty()) answers.firstNotNullOfOrNull { (_, answer) -> answer.exceptionOrNull() }?.let { throw it }
        withContext(Dispatchers.Default) { fromTopics = fromTopics + usable(mixed(pages)) }
    }

    /**
     * The next videos of the list, empty at its very end. Throws when there is nothing left on the device
     * and YouTube does not answer.
     */
    suspend fun more(): List<Video> = withContext(Dispatchers.Default) {
        var failure: Exception? = null
        repeat(MAX_ROUNDS) { round ->
            // The second time there were enough videos, but all of them from channels that were just there.
            if (failure == null && (round > 0 || fromTopics.size < FEW)) {
                try {
                    load()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failure = e
                }
            }
            take().ifEmpty { null }?.let { return@withContext it }
        }
        // The same channel again and again is still better than nothing.
        take(gap = 0).ifEmpty { failure?.let { throw it } ?: emptyList() }
    }

    /** The same for a list that loads page by page. */
    suspend fun page(): ResultPage<Video> = more().let { ResultPage(it, if (it.isEmpty()) null else ::page) }

    private fun usable(videos: List<Video>) = videos.filter(allowed).sortedBy { it.id in shownBefore }

    private fun take(gap: Int = CHANNEL_GAP): List<Video> {
        val videos = mix(sources + FeedSource(TOPICS_WEIGHT, fromTopics), PAGE, before = list, gap)
        list += videos
        // Also those that came from elsewhere. Kept here they would look like a supply that never ends.
        val inList = list.mapTo(HashSet(), Video::id)
        fromTopics = fromTopics.filter { it.id !in inList }
        return videos
    }

    private fun nextTopics(): Set<Topic> {
        // The first page needs some variety. After that one topic at a time is enough.
        var requests = if (following.isEmpty()) REQUESTS_AT_START else 1
        val topics = LinkedHashSet<Topic>()
        repeat(plan.size) {
            val topic = plan[step % plan.size]
            val isAtEnd = topic in following && following[topic] == null
            if (!isAtEnd && topic !in topics) {
                if (topics.isNotEmpty() && topic.requests > requests) return topics
                topics += topic
                requests -= topic.requests
            }
            step++
            if (requests <= 0) return topics
        }
        return topics
    }

    /** The music chart is the same everywhere, so it comes together with a search for the country. */
    private val Topic.requests get() = if (this == Topic.MUSIC && this !in following) 2 else 1

    private companion object {
        const val PAGE = 20
        const val FEW = 10
        const val TOPICS_WEIGHT = 2
        const val REQUESTS_AT_START = 3

        /** A page may hold nothing but videos that are known already. */
        const val MAX_ROUNDS = 3
    }
}
