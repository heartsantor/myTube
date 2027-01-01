package io.github.heartsantor.mytube.player

import io.github.heartsantor.mytube.model.Video
import kotlin.random.Random
import kotlinx.serialization.Serializable

/** A playlist or mix on YouTube of which more can be asked for. @property last the last of its videos that is known */
@Serializable
data class OpenList(val id: String, val last: String)

/**
 * The videos that play one after another. Every change makes a new queue, so undo only has to keep the old one.
 *
 * @property byHand the user has put it together, so it is nowhere else to be found
 * @property source goes on when few videos are left, see [continueQueue]
 */
data class PlayQueue(val videos: List<Video> = emptyList(), val index: Int = 0, val byHand: Boolean = false, val source: OpenList? = null) {
    val current: Video? get() = videos.getOrNull(index)

    /** @param repeat starts again after the last video */
    fun next(repeat: Boolean): PlayQueue? = when {
        index < videos.lastIndex -> copy(index = index + 1)
        repeat && videos.size > 1 -> copy(index = 0)
        else -> null
    }

    fun previous(): PlayQueue? = if (index > 0) copy(index = index - 1) else null

    fun insertNext(video: Video) = copy(videos = videos.toMutableList().apply { add((index + 1).coerceAtMost(size), video) })

    fun append(more: List<Video>) = copy(videos = videos + more)

    fun move(from: Int, to: Int): PlayQueue {
        if (from !in videos.indices || to !in videos.indices || from == to) return this
        return copy(
            videos = videos.toMutableList().apply { add(to, removeAt(from)) },
            index = when (index) {
                from -> to
                in (from + 1)..to -> index - 1
                in to..<from -> index + 1
                else -> index
            },
        )
    }

    /** Removing the current video makes the one after it current, or the one before it at the end. */
    fun remove(at: Int): PlayQueue {
        if (at !in videos.indices) return this
        val rest = videos.filterIndexed { i, _ -> i != at }
        return copy(videos = rest, index = (if (at < index) index - 1 else index).coerceIn(0, rest.lastIndex.coerceAtLeast(0)))
    }

    /** Only the current video stays. */
    fun clear() = PlayQueue(listOfNotNull(current))

    /** The current video goes on playing, so it becomes the first one. */
    fun shuffled(random: Random = Random): PlayQueue =
        copy(videos = listOfNotNull(current) + remove(index).videos.shuffled(random), index = 0)

    /** Lists know less about a video than its own page. */
    fun replaceCurrent(video: Video) = copy(videos = videos.mapIndexed { i, old -> if (i == index) video else old })

    /** Adds the next part of the [source]. One that brings nothing new was the last. */
    fun continued(more: List<Video>): PlayQueue {
        val known = videos.mapTo(HashSet(), Video::id)
        val new = more.filter { it.id !in known }
        return append(new).copy(source = if (new.isEmpty()) null else source?.copy(last = more.last().id))
    }

    /** The [list] the current video is from takes its place around it. What was in the queue already comes after it. */
    fun within(list: List<Video>, source: OpenList?): PlayQueue {
        val at = list.indexOfFirst { it.id == current?.id }
        val known = list.mapTo(HashSet(), Video::id)
        val queue = if (at < 0) append(list) else copy(videos = list + videos.filter { it.id !in known }, index = at)
        return queue.replaceCurrent(current ?: return this).copy(source = source)
    }

    /** Brings an [earlier] queue back without interrupting what plays now. */
    fun restoredFrom(earlier: PlayQueue): PlayQueue {
        val playing = current ?: return earlier
        val at = if (earlier.current?.id == playing.id) earlier.index else earlier.videos.indexOfFirst { it.id == playing.id }
        return if (at >= 0) earlier.copy(index = at) else earlier.insertNext(playing).copy(index = earlier.index + 1)
    }
}
