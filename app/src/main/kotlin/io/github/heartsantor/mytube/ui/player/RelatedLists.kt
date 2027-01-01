package io.github.heartsantor.mytube.ui.player

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.heartsantor.mytube.data.remote.ChannelTab
import io.github.heartsantor.mytube.data.remote.ResultPage
import io.github.heartsantor.mytube.data.remote.YouTubeRepository
import io.github.heartsantor.mytube.model.MediaItemRef
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.player.VideoDetails
import io.github.heartsantor.mytube.ui.PagedList
import kotlinx.coroutines.CoroutineScope

enum class RelatedFilter { ALL, CHANNEL }

/** The endless lists below a video. */
@Stable
class RelatedLists(private val videoId: String, private val youTube: YouTubeRepository, private val scope: CoroutineScope) {
    var filter by mutableStateOf(RelatedFilter.ALL)

    private var all: PagedList<MediaItemRef>? = null
    private var ofChannel: PagedList<MediaItemRef>? = null

    fun shown(details: VideoDetails, channelId: String): PagedList<MediaItemRef> = when (filter) {
        RelatedFilter.ALL -> all ?: related(details).also { all = it }
        RelatedFilter.CHANNEL -> ofChannel ?: uploads(details, channelId).also { ofChannel = it }
    }

    private fun related(details: VideoDetails) = PagedList(scope, MediaItemRef::key) {
        val more = details.extras.moreRelated
        ResultPage(known(details), more?.let { { youTube.moreRelated(it) } }).map { belowVideo(it, videoId) }
    }

    /** What is known of the channel is there at once; its page is only asked for when somebody wants to see it. */
    private fun uploads(details: VideoDetails, channelId: String) = PagedList(
        scope,
        MediaItemRef::key,
        initial = belowVideo(known(details), videoId).filter { it is Video && it.channelId == channelId },
    ) {
        youTube.channelTab(youTube.channel(channelId), ChannelTab.VIDEOS).map { belowVideo(it, videoId) }
    }

    private fun known(details: VideoDetails): List<MediaItemRef> = details.extras.related.ifEmpty { details.related }
}

/** Shorts have a shelf of their own, and next to a playing video nothing else should move. */
internal fun belowVideo(items: List<MediaItemRef>, videoId: String): List<MediaItemRef> = items.mapNotNull {
    if (it !is Video) it else if (it.isShort || it.id == videoId) null else it.copy(moving = null)
}
