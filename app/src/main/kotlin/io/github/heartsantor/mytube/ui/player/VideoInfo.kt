package io.github.heartsantor.mytube.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.remote.CommentOrder
import io.github.heartsantor.mytube.data.remote.VideoLabel
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.data.settings.ShortsPlace
import io.github.heartsantor.mytube.model.Channel
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.YouTubeIds
import io.github.heartsantor.mytube.player.PlaybackState
import io.github.heartsantor.mytube.player.RepeatMode
import io.github.heartsantor.mytube.player.VideoDetails
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.components.Avatar
import io.github.heartsantor.mytube.ui.components.ChannelName
import io.github.heartsantor.mytube.ui.components.MediaGrid
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.SectionTitle
import io.github.heartsantor.mytube.ui.components.ShortsShelf
import io.github.heartsantor.mytube.ui.components.SubscribeButton
import io.github.heartsantor.mytube.ui.components.VideoCardSkeleton
import io.github.heartsantor.mytube.ui.components.cardClickable
import io.github.heartsantor.mytube.ui.components.fullWidth
import io.github.heartsantor.mytube.ui.components.mediaItems
import io.github.heartsantor.mytube.ui.counted
import io.github.heartsantor.mytube.ui.formatCount
import io.github.heartsantor.mytube.ui.videoMeta
import io.github.heartsantor.mytube.ui.visible
import java.io.IOException
import kotlinx.coroutines.delay
import org.schabi.newpipe.extractor.exceptions.ExtractionException

/** True until the page of the video is there, or is known not to come. */
internal val PlaybackState.isLoadingDetails get() = details == null && error == null && !pageFailed

/**
 * The page below the video. Whatever is not known yet has its place already, so nothing jumps.
 *
 * @param active false while the player is small and nobody can see this
 * @param showRelated false when they have a column of their own
 */
@Composable
fun VideoInfo(
    state: PlaybackState,
    clock: PlayerClock,
    ui: PlayerUi,
    model: PlayerViewModel,
    active: Boolean,
    modifier: Modifier = Modifier,
    showRelated: Boolean = true,
) {
    val video = state.video ?: return
    val container = LocalContainer.current
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val progress by container.library.progress.collectAsStateWithLifecycle()
    val page = remember(model, video.id) { model.page(video.id) }
    val details = state.details
    val network = container.network
    val previewsComments = remember(video.id, settings) { !settings.hideComments && !(settings.dataSaver && network.isMetered) }
    if (active && details != null && details.liveChat == null && previewsComments) {
        LaunchedEffect(page) {
            // Somebody who only passes by does not need it.
            delay(FIRST_COMMENT_DELAY_MS)
            page.comments.start()
        }
    }

    val related = if (showRelated && !settings.hideRelated && details != null) page.related.shown(details, video.channelId) else null
    val paged = related?.collect()
    val items = paged?.items.orEmpty().visible()
    val grid = rememberGridState(page.place("page"))
    val stopped = if (related != null && paged != null) loadAhead(grid, related, paged, items.size) else false
    val shorts = remember(details) { details?.extras?.relatedShorts.orEmpty().distinctBy(Video::id) }.visible(ShortsPlace.HOME)
    val isNarrow = LocalConfiguration.current.screenWidthDp < 600
    val others = if (showRelated && state.error != null && details == null && !settings.hideRelated) rememberForYou().visible() else emptyList()
    val play = rememberPlaySuggestion()

    Column(modifier.navigationBarsPadding()) {
        MediaGrid(Modifier.weight(1f), grid) {
            fullWidth("info", bleed = true) { Head(state, settings, page, clock, ui, previewsComments, active) }
            if (state.pageFailed && state.error == null) {
                fullWidth("failed") { MessageBox(stringResource(R.string.load_failed), stringResource(R.string.try_again), container.playback::retryPage) }
            }
            when {
                others.isNotEmpty() -> {
                    fullWidth("others") { SectionTitle(stringResource(R.string.for_you)) }
                    mediaItems(others, progress, onPlay = play)
                }
                !showRelated || settings.hideRelated -> Unit
                related != null && paged != null -> {
                    if (video.channelId.isNotEmpty()) fullWidth("pills", bleed = true) { RelatedPills(page.related) }
                    // In several columns the shelf would leave a hole in the row above it.
                    val before = if (isNarrow) VIDEOS_BEFORE_SHORTS else 0
                    val shelf = shorts.takeIf { it.isNotEmpty() && page.related.filter == RelatedFilter.ALL }
                    mediaItems(if (shelf == null) items else items.take(before), progress, onPlay = play)
                    if (shelf != null) {
                        fullWidth("shorts", bleed = true) { ShortsShelf(shelf) }
                        mediaItems(items.drop(before), progress, onPlay = play)
                    }
                    fullWidth("end") { RelatedEnd(items, paged, stopped, related::loadMore) }
                }
                state.isLoadingDetails -> items(3, key = { "skeleton$it" }, contentType = { "skeleton" }) { VideoCardSkeleton() }
            }
        }
        NextBar(state) { ui.open(Panel.QUEUE) }
    }
}

/** When the page does not load, there should still be something to watch. */
@Composable
internal fun rememberForYou(): List<Video> {
    val library = LocalContainer.current.library
    return remember { library.forYou(20) }.collectAsStateWithLifecycle(emptyList()).value
}

@Composable
private fun Head(
    state: PlaybackState,
    settings: Settings,
    page: VideoPage,
    clock: PlayerClock,
    ui: PlayerUi,
    previewsComments: Boolean,
    active: Boolean,
) {
    val video = state.video ?: return
    val details = state.details
    Column(Modifier.padding(bottom = 12.dp)) {
        val tags = remember(details) { details?.let { hashtags(it.descriptionHtml) }.orEmpty() }
        // They are known later than the title, which should not jump away from under a finger.
        val top by animateDpAsState(if (tags.isEmpty()) 12.dp else 0.dp, label = "title")
        AnimatedVisibility(tags.isNotEmpty()) { Hashtags(tags) }
        if (video.title.isNotEmpty()) TitleBlock(video, state.marks.label, settings.deArrow, active, top) { ui.open(Panel.DESCRIPTION) }
        else if (state.isLoadingDetails) TitleSkeleton()
        if (video.channelId.isNotEmpty()) VideoChannel(video, details)
        else if (state.isLoadingDetails) ChannelSkeleton()
        if (video.title.isNotEmpty()) ActionRow(state, settings, clock, Modifier.padding(vertical = 6.dp))
        else if (state.isLoadingDetails) PillsSkeleton()
        if (!settings.hideComments) ConversationCards(state, page, ui, previewsComments)
    }
}

@Composable
private fun Hashtags(tags: List<String>) {
    val actions = LocalActions.current
    Row(Modifier.padding(horizontal = 4.dp)) {
        tags.forEach { tag ->
            Box(
                Modifier.weight(1f, fill = false).cardClickable(RoundedCornerShape(8.dp)) { actions.openLink(YouTubeIds.Link.Search(tag)) }
                    .minimumInteractiveComponentSize().padding(horizontal = 8.dp),
                Alignment.Center,
            ) {
                Text(
                    tag,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Opens the description. */
@Composable
private fun TitleBlock(video: Video, label: VideoLabel?, plain: Boolean, active: Boolean, top: Dp, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.description), onClick = onOpen)
            .padding(start = 12.dp, top = top, end = 12.dp, bottom = 12.dp),
        Arrangement.spacedBy(4.dp),
    ) {
        Text(
            plainTitle(video, plain) ?: video.title,
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                videoMeta(rememberLiveViewers(video, active)?.let { video.copy(views = it) } ?: video),
                Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(stringResource(R.string.watch_more), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = colors.onSurface, maxLines = 1)
        }
        if (label != null) Text(stringResource(label.text), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = colors.onSurfaceVariant)
    }
}

internal val VideoLabel.text: Int
    get() = when (this) {
        VideoLabel.SPONSOR -> R.string.whole_video_sponsor
        VideoLabel.SELF_PROMO -> R.string.whole_video_selfpromo
        VideoLabel.EXCLUSIVE_ACCESS -> R.string.whole_video_access
    }

/** How many watch a stream at the moment, null until asked for the first time. */
@Composable
private fun rememberLiveViewers(video: Video, active: Boolean): Long? {
    if (!video.isLive) return null
    val youTube = LocalContainer.current.youTube
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var viewers by remember(video.id) { mutableStateOf<Long?>(null) }
    if (active) LaunchedEffect(video.id, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(VIEWERS_EVERY_MS)
                try {
                    youTube.liveViewers(video.id)?.let { viewers = it }
                } catch (_: IOException) {
                    // The number from before is good enough.
                } catch (_: ExtractionException) {
                }
            }
        }
    }
    return viewers
}

/** What volunteers have called the video, if the user wants calmer titles and there is one. */
@Composable
internal fun plainTitle(video: Video, wanted: Boolean): String? {
    val deArrow = LocalContainer.current.deArrow
    return rememberLoaded(video.id, wanted) { if (wanted) deArrow.branding(video.id)?.title else null }?.takeIf { it != video.title }
}

@Composable
internal fun VideoChannel(video: Video, details: VideoDetails?, modifier: Modifier = Modifier) {
    if (video.channelId.isEmpty()) return
    val actions = LocalActions.current
    val subscribers = details?.channelSubscribers?.takeIf { it > 0 }
    val channel: @Composable (Modifier) -> Unit = { place ->
        Row(
            place.cardClickable(RoundedCornerShape(8.dp)) { actions.openChannel(video.channelId) }
                .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 6.dp),
            Arrangement.spacedBy(8.dp),
            Alignment.CenterVertically,
        ) {
            Avatar(video.channelAvatar, 36.dp, Modifier.padding(end = 4.dp), video.channelName)
            ChannelName(video.channelName, details?.channelVerified == true, Modifier.weight(1f, fill = false))
            if (subscribers != null) SubscriberCount(subscribers)
        }
    }
    val button = @Composable { SubscribeButton(Channel(video.channelId, video.channelName, video.channelAvatar)) }
    // Side by side, large letters would leave no room for the name.
    if (LocalDensity.current.fontScale > 1.3f) {
        Column(modifier.fillMaxWidth()) {
            channel(Modifier.fillMaxWidth())
            Box(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) { button() }
        }
    } else {
        Row(modifier.fillMaxWidth().padding(end = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            channel(Modifier.weight(1f))
            button()
        }
    }
}

@Composable
private fun SubscriberCount(count: Long) {
    val spoken = counted(R.plurals.subscribers, count)
    Text(
        formatCount(count),
        Modifier.clearAndSetSemantics { contentDescription = spoken },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
    )
}

@Composable
private fun ConversationCards(state: PlaybackState, page: VideoPage, ui: PlayerUi, previewsComments: Boolean) {
    val details = state.details
    val modifier = Modifier.padding(start = 12.dp, top = 4.dp, end = 12.dp, bottom = 4.dp)
    if (details == null) {
        if (state.isLoadingDetails) {
            Box(modifier.fillMaxWidth().height(86.dp).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f), RoundedCornerShape(12.dp)))
        }
        return
    }
    if (details.liveChat != null) {
        PageCard(stringResource(R.string.live_chat), null, { ui.open(Panel.COMMENTS) }, modifier) { CardHint(stringResource(R.string.watch_chat_about)) }
        return
    }
    val comments = page.comments
    val first = if (comments.isStarted) comments.list(CommentOrder.TOP).collect() else null
    val count = maxOf(comments.count, details.extras.commentCount)
    // A video whose comments are turned off has no number either, but only the list itself tells that for sure.
    val isUnsure = count < 0 && if (first == null) previewsComments else first.loading && first.items.isEmpty()
    if (!comments.disabled && !isUnsure) CommentsCard(first?.items?.firstOrNull(), count, { ui.open(Panel.COMMENTS) }, modifier)
    if (details.extras.chatReplay != null) {
        PageCard(stringResource(R.string.watch_chat_replay), null, { ui.open(Panel.CHAT) }, modifier) { CardHint(stringResource(R.string.watch_chat_replay_about)) }
    }
}

/** What comes after this video. Opens the queue. */
@Composable
private fun NextBar(state: PlaybackState, onOpen: () -> Unit) {
    val queue = state.queue
    val next = queue.getOrNull(state.queueIndex + 1) ?: queue.firstOrNull().takeIf { state.repeatMode == RepeatMode.ALL && queue.size > 1 } ?: return
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().background(colors.surfaceContainer).clickable(onClickLabel = stringResource(R.string.queue), onClick = onOpen)
            .heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 6.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.watch_next, next.title),
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                stringResource(R.string.watch_queue_position, state.queueIndex + 1, queue.size),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        Icon(Icons.Filled.KeyboardArrowUp, null, tint = colors.onSurface)
    }
}

@Composable
private fun TitleSkeleton() {
    Column(Modifier.padding(horizontal = 12.dp, vertical = 14.dp), Arrangement.spacedBy(8.dp)) {
        Bar(0.9f, 16.dp)
        Bar(0.6f, 16.dp)
        Bar(0.4f, 12.dp)
    }
}

@Composable
private fun ChannelSkeleton() {
    Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape))
        Bar(0.4f, 14.dp)
    }
}

@Composable
private fun PillsSkeleton() {
    Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), Arrangement.spacedBy(8.dp)) {
        repeat(3) { Spacer(Modifier.size(width = 96.dp, height = 36.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)) }
    }
}

@Composable
private fun Bar(width: Float, height: Dp) =
    Spacer(Modifier.fillMaxWidth(width).height(height).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp)))

private const val FIRST_COMMENT_DELAY_MS = 2_000L
private const val VIEWERS_EVERY_MS = 60_000L
private const val VIDEOS_BEFORE_SHORTS = 2
