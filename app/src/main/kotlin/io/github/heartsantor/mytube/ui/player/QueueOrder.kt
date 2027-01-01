package io.github.heartsantor.mytube.ui.player

import io.github.heartsantor.mytube.model.Video

/**
 * A name for every place in the queue that stays with its video when the order changes, although the
 * same video may be in the queue more than once.
 */
internal fun queueKeys(queue: List<Video>): List<String> {
    val seen = HashMap<String, Int>()
    return queue.map { video ->
        val count = seen.getOrDefault(video.id, 0)
        seen[video.id] = count + 1
        "${video.id}#$count"
    }
}

/** This list after [from] has taken the place of [to]. */
internal fun List<String>.moved(from: String, to: String): List<String> {
    val target = indexOf(to)
    if (target < 0 || from !in this) return this
    return (this - from).toMutableList().apply { add(target, from) }
}
