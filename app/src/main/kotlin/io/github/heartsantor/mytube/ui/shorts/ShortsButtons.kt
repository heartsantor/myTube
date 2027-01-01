package io.github.heartsantor.mytube.ui.shorts

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.AppContainer
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.player.VideoDetails
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.components.focusFrame
import io.github.heartsantor.mytube.ui.components.shareLink
import io.github.heartsantor.mytube.ui.formatCount

/** The opinion of the user about one Short. It stays on this device. */
internal class Like(private val container: AppContainer, private val video: () -> Video, val rating: Boolean?) {
    fun rate(liked: Boolean?) {
        val video = video()
        container.launch { reactions.rate(video, liked) }
    }
}

@Composable
internal fun rememberLike(video: Video): Like {
    val container = LocalContainer.current
    val latest by rememberUpdatedState(video)
    val rating by remember(video.id) { container.reactions.rating(video.id) }.collectAsStateWithLifecycle(null)
    return remember(container, rating) { Like(container, { latest }, rating) }
}

@Composable
internal fun ShortsButtons(
    video: Video,
    details: VideoDetails?,
    like: Like,
    settings: Settings,
    ui: ShortsUi,
    /** In dp. */
    pageHeight: Float,
    focus: ShortsFocus,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val actions = LocalActions.current
    val container = LocalContainer.current
    val isTv = LocalIsTv.current
    // A phone held sideways has no room for six labels, and large letters need even more.
    val labels = pageHeight >= 6 * (54 + 16 * LocalDensity.current.fontScale) + 80
    // Nobody is asked about Shorts that are only passed by.
    val countDislikes = settings.showDislikes && details != null
    val dislikes by produceState<Long?>(null, video.id, countDislikes) {
        value = if (countDislikes) container.votes.votes(video.id)?.dislikes else null
    }
    val commentCount = details?.extras?.commentCount?.takeIf { it >= 0 }

    Column(
        modifier
            .padding(bottom = if (labels) 20.dp else 4.dp)
            .onKeyEvent { event ->
                (event.key == Key.DirectionLeft && event.type == KeyEventType.KeyDown).also { if (it) focus.picture.request() }
            }
            .verticalFocusGroup(),
        Arrangement.spacedBy(if (labels) 4.dp else 0.dp),
        Alignment.CenterHorizontally,
    ) {
        RateButton(
            like.rating == true, { like.rate(if (it) true else null) }, Icons.Outlined.ThumbUp, Icons.Filled.ThumbUp,
            stringResource(R.string.like), details?.likes?.takeIf { it >= 0 }, labels, Modifier.focusRequester(focus.buttons),
        )
        RateButton(
            like.rating == false, { like.rate(if (it) false else null) }, Icons.Outlined.ThumbDown, Icons.Filled.ThumbDown,
            stringResource(R.string.dislike), dislikes, labels,
        )
        if (!settings.hideComments) {
            ColumnButton(
                Icons.AutoMirrored.Outlined.Comment, stringResource(R.string.comments), { ui.sheet = ShortsSheet.COMMENTS }, labels,
                count = commentCount,
            )
        }
        // Televisions have nobody to share with.
        if (!isTv) ColumnButton(Icons.Outlined.Share, stringResource(R.string.share), { shareLink(context, video.title, video.url) }, labels)
        ColumnButton(Icons.Outlined.BookmarkBorder, stringResource(R.string.save), { actions.save(video) }, labels)
        ColumnButton(Icons.Filled.MoreHoriz, stringResource(R.string.more_options), { ui.sheet = ShortsSheet.MENU }, labels = false)
    }
}

/** @param count is shown instead of the [label], which a screen reader always says */
@Composable
private fun ColumnButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    labels: Boolean,
    modifier: Modifier = Modifier,
    count: Long? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    ButtonBody(
        icon, count?.let { formatCount(it) } ?: label, labels,
        modifier.focusFrame(interaction, ButtonShape).clip(ButtonShape)
            .clickable(interaction, ripple(), role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = listOfNotNull(label, count?.let { formatCount(it) }).joinToString() },
    )
}

@Composable
private fun RateButton(
    on: Boolean,
    onChange: (Boolean) -> Unit,
    icon: ImageVector,
    iconOn: ImageVector,
    label: String,
    count: Long?,
    labels: Boolean,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val scale = remember { Animatable(1f) }
    var tapped by remember { mutableStateOf(false) }
    LaunchedEffect(on) {
        // Only an answer to the finger; a Short that was liked before stays calm.
        if (!on || !tapped) return@LaunchedEffect
        scale.animateTo(0.75f, tween(90))
        scale.animateTo(1f, spring(Spring.DampingRatioHighBouncy, Spring.StiffnessMediumLow))
    }
    ButtonBody(
        if (on) iconOn else icon, count?.let { formatCount(it) } ?: label, labels,
        modifier.focusFrame(interaction, ButtonShape).clip(ButtonShape)
            .toggleable(on, interaction, ripple(), role = Role.Checkbox) { tapped = true; onChange(it) }
            .semantics(mergeDescendants = true) { contentDescription = listOfNotNull(label, count?.let { formatCount(it) }).joinToString() },
        Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value },
    )
}

@Composable
private fun ButtonBody(icon: ImageVector, text: String, showText: Boolean, modifier: Modifier, iconModifier: Modifier = Modifier) {
    Column(
        modifier.width(64.dp).heightIn(min = 48.dp).padding(vertical = 4.dp),
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        ShadowIcon(icon, iconModifier.size(28.dp))
        if (showText) {
            Text(
                text, Modifier.padding(top = 2.dp).clearAndSetSemantics { },
                style = MaterialTheme.typography.labelMedium.onPicture(), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A single sign on the picture, such as the arrow back. */
@Composable
internal fun OverlayButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier.size(48.dp).focusFrame(interaction, CircleShape).clip(CircleShape)
            .clickable(interaction, ripple(), role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        Alignment.Center,
    ) { ShadowIcon(icon, Modifier.size(26.dp)) }
}

/** White, with a dark copy below it that keeps it visible on snow. */
@Composable
internal fun ShadowIcon(icon: ImageVector, modifier: Modifier = Modifier) {
    Box(modifier) {
        Icon(icon, contentDescription = null, Modifier.matchParentSize().offset(y = 1.dp), tint = Color.Black.copy(alpha = 0.4f))
        Icon(icon, contentDescription = null, Modifier.matchParentSize(), tint = Color.White)
    }
}

internal fun TextStyle.onPicture() =
    copy(color = Color.White, shadow = Shadow(Color.Black.copy(alpha = 0.7f), Offset(0f, 1f), blurRadius = 6f))

internal val BUTTONS_WIDTH = 72.dp
private val ButtonShape = RoundedCornerShape(12.dp)
