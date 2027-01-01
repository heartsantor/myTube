package io.github.heartsantor.mytube.data.feed

import io.github.heartsantor.mytube.model.Video

/** Where a feed takes its videos from, the best ones first. The higher the [weight], the more often it has a turn. */
class FeedSource(val weight: Int, val videos: List<Video>)

/** So many videos of others lie between two of the same channel. */
const val CHANNEL_GAP = 4

/**
 * Up to [count] videos from all [sources] in turn, starting with the one that has the most weight.
 *
 * A video that would bring its channel back too early is passed over and stays in its source for later.
 * That is why there can be fewer than [count] although the sources are not empty.
 *
 * @param before what is in the list already
 */
fun mix(sources: List<FeedSource>, count: Int, before: List<Video> = emptyList(), gap: Int = CHANNEL_GAP): List<Video> {
    val known = before.mapTo(HashSet(), Video::id)
    val left = sources.map { source -> source.videos.filterTo(ArrayList()) { it.id !in known } }
    val list = before.takeLast(gap).toMutableList()
    val first = list.size
    val credit = IntArray(sources.size)
    repeat(count) {
        val near = list.takeLast(gap).map(Video::channel).filter(String::isNotEmpty)
        val next = left.map { videos -> videos.find { it.channel !in near } }
        val able = next.indices.filter { next[it] != null }
        // Everybody who has something to offer saves up, and whoever gets the turn pays for it.
        able.forEach { credit[it] += sources[it].weight }
        val chosen = able.maxByOrNull { credit[it] } ?: return list.drop(first)
        credit[chosen] -= able.sumOf { sources[it].weight }
        val video = next[chosen] ?: return list.drop(first)
        list += video
        left.forEach { videos -> videos.removeAll { it.id == video.id } }
    }
    return list.drop(first)
}

private val Video.channel get() = channelId.ifEmpty { channelName }
