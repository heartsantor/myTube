package io.github.heartsantor.mytube.ui.shorts

import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.ui.ShortRoute

/**
 * A Short that was tapped somewhere.
 *
 * @param list what it was part of
 * @param fromChannel it was tapped on the page of its channel, whose other Shorts come next
 */
data class OpenedShort(val video: Video, val list: List<Video> = emptyList(), val fromChannel: Boolean = false) {

    /** A route is a text, which would grow too long for a list. The page looks here for it. */
    fun handOver(): ShortRoute {
        last = this
        return ShortRoute(video.id)
    }

    companion object {
        private var last: OpenedShort? = null

        /** After the system has ended the app in the background, only the id is left. */
        fun of(route: ShortRoute): OpenedShort =
            last?.takeIf { it.video.id == route.id } ?: OpenedShort(Video(route.id, "", isShort = true))
    }
}
