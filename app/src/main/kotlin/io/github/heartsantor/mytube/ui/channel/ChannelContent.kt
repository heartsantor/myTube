package io.github.heartsantor.mytube.ui.channel

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.fromHtml
import io.github.heartsantor.mytube.data.remote.ChannelAbout
import io.github.heartsantor.mytube.data.remote.ChannelDetails
import io.github.heartsantor.mytube.data.remote.ChannelOrder
import io.github.heartsantor.mytube.data.remote.ChannelShelf
import io.github.heartsantor.mytube.data.remote.ChannelTab
import io.github.heartsantor.mytube.data.remote.ResultPage
import io.github.heartsantor.mytube.data.remote.YouTubeRepository
import io.github.heartsantor.mytube.model.MediaItemRef
import io.github.heartsantor.mytube.model.Post
import io.github.heartsantor.mytube.ui.PagedList
import io.github.heartsantor.mytube.ui.formatAge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A channel with everything that has been opened on its page so far. */
class ChannelContent(val details: ChannelDetails, private val scope: CoroutineScope, private val youTube: YouTubeRepository) {
    private val lists = HashMap<Pair<ChannelTab, ChannelOrder>, PagedList<MediaItemRef>>()

    /** Loaded when it is first looked at, and then kept. */
    fun list(tab: ChannelTab, order: ChannelOrder): PagedList<MediaItemRef> = lists.getOrPut(tab to order) {
        PagedList(scope, MediaItemRef::key) { youTube.channelTab(details, tab, order) }
    }

    val home by lazy { PagedList(scope, ChannelShelf::key) { ResultPage(youTube.channelHome(details), null) } }

    val posts by lazy { PagedList(scope, { it: PostItem -> it.post.id }) { readable(youTube.channelPosts(details.channel)) } }

    /** Reading HTML takes a while, and must not hold up the scrolling. */
    private suspend fun readable(page: ResultPage<Post>): ResultPage<PostItem> = withContext(Dispatchers.Default) {
        ResultPage(
            page.items.map(::PostItem),
            page.next?.let { next -> { readable(next()) } },
        )
    }

    private val _about = MutableStateFlow(AboutState())
    val about = _about.asStateFlow()

    /** Does nothing when it is here already. */
    fun loadAbout() {
        if (_about.value.isLoading || _about.value.isLoaded) return
        _about.value = AboutState(isLoading = true)
        scope.launch {
            _about.value = try {
                AboutState(youTube.channelAbout(details), isLoaded = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AboutState(error = e)
            }
        }
    }
}

/** A post that is ready to be drawn. */
class PostItem(val post: Post) {
    val text = AnnotatedString.fromHtml(post.textHtml)
    val age = post.publishedAt?.let(::formatAge) ?: post.publishedText
}

/** [about] can be null although [isLoaded] is true, because not every channel tells something about itself. */
class AboutState(val about: ChannelAbout? = null, val isLoading: Boolean = false, val isLoaded: Boolean = false, val error: Exception? = null)
