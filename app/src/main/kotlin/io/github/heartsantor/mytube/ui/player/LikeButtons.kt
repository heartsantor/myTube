package io.github.heartsantor.mytube.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.focusFrame

/**
 * Like and dislike in one shape. Both stay on this device and shape the suggestions.
 *
 * @param onPicture white signs without a background of their own, for use on the video
 */
@Composable
fun LikeButtons(video: Video, modifier: Modifier = Modifier, likes: String? = null, dislikes: String? = null, onPicture: Boolean = false) {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val resources = LocalResources.current
    val rating by remember(video.id) { container.reactions.rating(video.id) }.collectAsStateWithLifecycle(null)

    fun rate(liked: Boolean?) {
        container.launch { reactions.rate(video, liked) }
        val text = when (liked) {
            true -> R.string.added_to_liked
            false -> R.string.disliked
            null -> return
        }
        messages.show(resources.getString(text))
    }
    val content = if (onPicture) Color.White else MaterialTheme.colorScheme.onSurface
    Row(
        modifier.then(if (onPicture) Modifier else Modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(18.dp))),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RateButton(
            rating == true, { rate(if (it) true else null) },
            Icons.Outlined.ThumbUp, Icons.Filled.ThumbUp, stringResource(R.string.like), likes, content, onPicture,
        )
        if (!onPicture) Box(Modifier.size(width = 1.dp, height = 20.dp).background(content.copy(alpha = 0.2f)))
        RateButton(
            rating == false, { rate(if (it) false else null) },
            Icons.Outlined.ThumbDown, Icons.Filled.ThumbDown, stringResource(R.string.dislike), dislikes, content, onPicture,
        )
    }
}

@Composable
private fun RateButton(
    on: Boolean,
    onChange: (Boolean) -> Unit,
    icon: ImageVector,
    iconOn: ImageVector,
    label: String,
    count: String?,
    color: Color,
    onPicture: Boolean,
) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(18.dp)
    val scale = remember { Animatable(1f) }
    var tapped by remember { mutableStateOf(false) }
    LaunchedEffect(on) {
        // Only an answer to the finger; a page that opens with a liked video stays calm.
        if (!on || !tapped) return@LaunchedEffect
        scale.animateTo(0.75f, tween(90))
        scale.animateTo(1f, spring(Spring.DampingRatioHighBouncy, Spring.StiffnessMediumLow))
    }
    NamedOnFocus(label, interaction) {
        Row(
            Modifier.focusFrame(interaction, shape).clip(shape)
                .toggleable(on, interaction, ripple(), role = Role.Checkbox) { tapped = true; onChange(it) }
                .height(if (onPicture) 44.dp else 36.dp).widthIn(min = 48.dp).padding(horizontal = 12.dp),
            Arrangement.Center, Alignment.CenterVertically,
        ) {
            Icon(
                if (on) iconOn else icon, label,
                Modifier.size(20.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value },
                tint = color,
            )
            if (count != null) Text(count, Modifier.padding(start = 6.dp), color = color, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}
