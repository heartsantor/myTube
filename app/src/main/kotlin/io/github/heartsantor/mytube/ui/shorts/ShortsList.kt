package io.github.heartsantor.mytube.ui.shorts

import io.github.heartsantor.mytube.model.Video
import kotlin.random.Random

/** A new Short of a subscribed channel comes after every so many others. */
internal const val OWN_EVERY = 3

/** How far back the watched and liked ones may be that decide what comes next. */
private const val LATEST = 10

/** The Shorts behind the pager. It grows at its end and never holds one twice. */
internal data class ShortsList(
    val videos: List<Video> = emptyList(),
    /** Watched before. They only come when there is nothing new. */
    val later: List<Video> = emptyList(),
) {
    /** @param watched ids of the videos that may wait */
    fun plus(found: List<Video>, watched: Set<String> = emptySet()): ShortsList {
        val known = (videos + later).mapTo(HashSet(), Video::id)
        val (seen, new) = found.filter { known.add(it.id) }.partition { it.id in watched }
        return ShortsList(videos + new, later + seen)
    }

    /**
     * For the list of a channel: the opened Short goes to its place in it, so that both directions work. Later
     * pages just follow.
     */
    fun plusInOrder(found: List<Video>): ShortsList {
        val opened = videos.singleOrNull() ?: return plus(found)
        val place = found.indexOfFirst { it.id == opened.id }
        return if (place < 0) plus(found) else ShortsList().plus(found.take(place) + opened + found.drop(place))
    }

    fun plusLater() = ShortsList(videos + later)

    /** Stores what has become known about a video since it was found. */
    fun with(video: Video): ShortsList =
        if (videos.none { it.id == video.id && it != video }) this
        else copy(videos = videos.map { if (it.id == video.id) video else it })
}

/** The Shorts of the list one was opened from, or only that one if it is not in there. */
internal fun shortsAround(opened: Video, list: List<Video>): List<Video> =
    list.filter { it.isShort }.takeIf { shorts -> shorts.any { it.id == opened.id } } ?: listOf(opened)

/** The Short whose relatives are shown, a different one each time. Null for somebody who starts from nothing. */
internal fun chooseSeed(watched: List<Video>, liked: List<Video>, own: List<Video>, random: Random = Random): String? =
    (watched.take(LATEST) + liked.take(LATEST)).randomOrNull(random)?.id ?: own.firstOrNull()?.id

/** Spreads the new Shorts of subscribed channels over what YouTube suggests. */
internal fun mixShorts(found: List<Video>, own: List<Video>): List<Video> =
    found.chunked(OWN_EVERY).flatMapIndexed { i, part -> part + listOfNotNull(own.getOrNull(i)) }
