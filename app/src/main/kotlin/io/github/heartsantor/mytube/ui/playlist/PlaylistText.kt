package io.github.heartsantor.mytube.ui.playlist

import io.github.heartsantor.mytube.model.Video

/** YouTube makes a temporary list out of a link with video ids, but takes no more than this. */
const val LINK_LIMIT = 50

/** Android refuses to hand very long texts to another app. */
const val TEXT_LIMIT = 500

fun temporaryPlaylistUrl(videos: List<Video>): String =
    "https://www.youtube.com/watch_videos?video_ids=" + videos.take(LINK_LIMIT).joinToString(",") { it.id }

/** The [name] of a playlist and its videos with links, for a message to somebody. */
fun playlistAsText(name: String, videos: List<Video>): String = buildString {
    append(name).append('\n')
    videos.take(TEXT_LIMIT).forEachIndexed { i, video ->
        append('\n').append(i + 1).append(". ").append(video.title).append('\n').append(video.url).append('\n')
    }
}
