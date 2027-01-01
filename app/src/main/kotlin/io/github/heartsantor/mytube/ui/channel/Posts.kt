package io.github.heartsantor.mytube.ui.channel

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.model.PollChoice
import io.github.heartsantor.mytube.model.Post
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.PagedList
import io.github.heartsantor.mytube.ui.PostRoute
import io.github.heartsantor.mytube.ui.components.ActionPill
import io.github.heartsantor.mytube.ui.components.Avatar
import io.github.heartsantor.mytube.ui.components.MediaGrid
import io.github.heartsantor.mytube.ui.components.MetaLine
import io.github.heartsantor.mytube.ui.components.PlaylistRow
import io.github.heartsantor.mytube.ui.components.RoundIconButton
import io.github.heartsantor.mytube.ui.components.ScreenPadding
import io.github.heartsantor.mytube.ui.components.VideoRow
import io.github.heartsantor.mytube.ui.components.cardClickable
import io.github.heartsantor.mytube.ui.components.focusFrame
import io.github.heartsantor.mytube.ui.components.fullWidth
import io.github.heartsantor.mytube.ui.components.listEnd
import io.github.heartsantor.mytube.ui.components.rememberTextLinks
import io.github.heartsantor.mytube.ui.components.remembersFocus
import io.github.heartsantor.mytube.ui.components.shareLink
import io.github.heartsantor.mytube.ui.components.withLinkColor
import io.github.heartsantor.mytube.ui.counted
import kotlin.math.roundToInt

@Composable
fun PostList(posts: PagedList<PostItem>, grid: LazyGridState) {
    val actions = LocalActions.current
    val settings by LocalContainer.current.settings.settings.collectAsStateWithLifecycle()
    val state by posts.state.collectAsStateWithLifecycle()
    val nothing = stringResource(R.string.nothing_here)
    CompositionLocalProvider(LocalUriHandler provides rememberTextLinks()) {
        MediaGrid(state = grid, onEndReached = { if (state.error == null) posts.loadMore() }) {
            state.items.forEach { item ->
                fullWidth(item.post.id, bleed = true) {
                    // Long lines are hard to read on a wide screen.
                    Box(Modifier.fillMaxWidth(), Alignment.TopCenter) {
                        PostCard(item, Modifier.widthIn(max = 640.dp)) {
                            if (!settings.hideComments) CommentsPill(item.post) { actions.open(PostRoute(item.post.id, item.post.channel.id)) }
                        }
                    }
                }
            }
            listEnd(state, state.items.isEmpty(), posts::loadMore, nothing, skeletons = false)
        }
    }
}

@Composable
private fun CommentsPill(post: Post, onClick: () -> Unit) {
    val text = if (post.comments > 0) counted(R.plurals.channel_page_comments, post.comments) else stringResource(R.string.comments)
    ActionPill(text, Icons.AutoMirrored.Outlined.Comment, onClick)
}

/** @param comments the way to them, where they are not on the same page */
@Composable
internal fun PostCard(item: PostItem, modifier: Modifier, comments: @Composable () -> Unit = {}) {
    val post = item.post
    val context = LocalContext.current
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        PostText(item)
        post.images.forEach { PostPicture(it) }
        Attachment(post)
        if (post.pollChoices.isNotEmpty()) Poll(post)
        Row(Modifier.padding(start = ScreenPadding, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { if (post.likes > 0) MetaLine(counted(R.plurals.channel_page_likes, post.likes)) }
            comments()
            if (!LocalIsTv.current) {
                RoundIconButton(Icons.Outlined.Share, stringResource(R.string.share), { shareLink(context, post.channel.name, post.url) }, size = 20.dp)
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun PostPicture(url: String) {
    val isTv = LocalIsTv.current
    val interaction = remember { MutableInteractionSource() }
    AsyncImage(
        url,
        contentDescription = stringResource(R.string.channel_page_picture),
        // A remote can only scroll to what takes the focus, and the whole picture has to fit on the screen then.
        Modifier.focusFrame(interaction, RectangleShape).focusable(isTv, interaction)
            .fillMaxWidth().heightIn(min = 120.dp, max = if (isTv) 360.dp else 640.dp).background(MaterialTheme.colorScheme.surfaceVariant),
        contentScale = ContentScale.Fit,
    )
}

/** Long texts are cut off, because most people only look for the pictures or the next post. */
@Composable
private fun PostText(item: PostItem) {
    val post = item.post
    var isOpen by rememberSaveable { mutableStateOf(false) }
    var isCut by rememberSaveable { mutableStateOf(false) }
    val canChange = isCut || isOpen
    val toggle = Modifier.cardClickable(RoundedCornerShape(8.dp)) { if (canChange) isOpen = !isOpen }
    // A remote cannot reach links inside of something clickable, so there only "more" is. Without links it needs
    // the whole text as a place to stop at.
    val asWhole = if (LocalIsTv.current) remember(item) { !item.text.hasLinkAnnotations(0, item.text.length) } else canChange
    Column(
        Modifier.fillMaxWidth().remembersFocus(post.id).then(if (asWhole) toggle else Modifier)
            .padding(horizontal = ScreenPadding, vertical = 8.dp),
        Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(post.channel.avatar, 36.dp, name = post.channel.name)
            Column {
                Text(post.channel.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (item.age != null) MetaLine(item.age)
            }
        }
        if (item.text.isNotEmpty()) {
            Text(
                item.text.withLinkColor(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = if (isOpen) Int.MAX_VALUE else 5,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (!isOpen) isCut = it.hasVisualOverflow },
            )
        }
        if (canChange) {
            Text(
                stringResource(if (isOpen) R.string.channel_page_less else R.string.channel_page_more),
                if (asWhole) Modifier else toggle,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Attachment(post: Post) {
    val actions = LocalActions.current
    val progress by LocalContainer.current.library.progress.collectAsStateWithLifecycle()
    post.video?.let { video ->
        VideoRow(video, progress[video.id], { actions.play(video, listOf(video)) }, { actions.showMenu(video, null) })
    }
    post.playlist?.let { playlist ->
        PlaylistRow(playlist.title, playlist.thumbnail, playlist.videoCount, playlist.channelName, { actions.openPlaylist(playlist.id) })
    }
}

/** Only to look at, because voting needs an account. */
@Composable
private fun Poll(post: Post) {
    Column(Modifier.padding(horizontal = ScreenPadding), Arrangement.spacedBy(8.dp)) {
        post.pollChoices.forEach { PollLine(it) }
        if (post.pollVotes >= 0) MetaLine(counted(R.plurals.channel_page_votes, post.pollVotes))
    }
}

@Composable
private fun PollLine(choice: PollChoice) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(8.dp)).background(colors.surfaceContainer)) {
        val share = choice.share?.coerceIn(0f, 1f)
        if (share != null) Box(Modifier.fillMaxWidth(share).fillMaxHeight().background(colors.surfaceContainerHighest))
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            Arrangement.spacedBy(12.dp),
            Alignment.CenterVertically,
        ) {
            if (choice.image != null) {
                AsyncImage(choice.image, null, Modifier.size(56.dp).clip(RoundedCornerShape(4.dp)), contentScale = ContentScale.Crop)
            }
            Text(choice.text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.onSurface)
            if (share != null) {
                Text("${(share * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge, color = colors.onSurface, fontWeight = FontWeight.Bold)
            }
        }
    }
}
