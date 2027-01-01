package io.github.heartsantor.mytube.ui.player

import androidx.compose.runtime.Stable
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.data.remote.YouTubeRepository
import io.github.heartsantor.mytube.model.YouTubeIds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

class PlayerViewModel(private val container: AppContainer) : ViewModel() {
    private var current: VideoPage? = null

    fun page(videoId: String): VideoPage = current?.takeIf { it.videoId == videoId }
        ?: VideoPage(videoId, container.youTube, viewModelScope).also {
            current?.close()
            current = it
        }
}

/**
 * What the page of a video and its panels have loaded, and where the user was in it. It is kept until another
 * video plays, so that a panel opens again just as it was left.
 */
@Stable
class VideoPage(val videoId: String, youTube: YouTubeRepository, parent: CoroutineScope) {
    private val scope = CoroutineScope(parent.coroutineContext + SupervisorJob(parent.coroutineContext[Job]))
    private val places = HashMap<Any, ListPlace>()

    val related = RelatedLists(videoId, youTube, scope)
    val comments = CommentLists(scope, YouTubeIds.videoUrl(videoId)) { order -> youTube.comments(videoId, order) }
    val chat = ChatFeed(youTube::liveChat, youTube::chatReplay, ChatItem::from)
    val transcript = TranscriptText(videoId, youTube, scope)

    /** Null until somebody has opened it. */
    var description: AnnotatedString? = null

    fun place(list: Any, start: Int = 0): ListPlace = places.getOrPut(list) { ListPlace(start) }

    fun close() = scope.cancel()
}
