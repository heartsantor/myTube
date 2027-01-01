package io.github.heartsantor.mytube.ui.components

import android.animation.ValueAnimator
import android.os.Build
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.lazy.grid.LazyGridLayoutInfo
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.heartsantor.mytube.data.settings.PreviewMode
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs

/** Somebody who only scrolls past does not want to see anything move. */
private const val REST_MS = 900L

/** Key of the one card whose picture moves. */
val LocalMovingCard = compositionLocalOf<State<Any?>?> { null }

/** The card in the middle of the screen, once the list has come to rest. */
@Composable
fun rememberMovingCard(state: LazyGridState): State<Any?> {
    val allowed = movingPicturesAllowed() && !LocalIsTv.current
    return produceState<Any?>(null, state, allowed) {
        value = null
        if (!allowed) return@produceState
        snapshotFlow { if (state.isScrollInProgress) null else state.layoutInfo.middleVideo() }.distinctUntilChanged().collectLatest { key ->
            value = null
            delay(REST_MS)
            value = key
        }
    }
}

private fun LazyGridLayoutInfo.middleVideo(): Any? {
    val middle = (viewportStartOffset + viewportEndOffset) / 2
    return visibleItemsInfo.filter { (it.key as? String)?.startsWith("v:") == true }
        .minByOrNull { abs(it.offset.y + it.size.height / 2 - middle) }?.key
}

@Composable
private fun movingPicturesAllowed(): Boolean {
    val container = LocalContainer.current
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    // Older versions cannot show moving WebP pictures.
    if (Build.VERSION.SDK_INT < 28 || settings.dataSaver || !ValueAnimator.areAnimatorsEnabled()) return false
    return when (settings.previews) {
        PreviewMode.ALWAYS -> true
        PreviewMode.WIFI -> !container.network.isMetered
        PreviewMode.OFF -> false
    }
}

/**
 * Lies over the thumbnail of [video] while its card is the one in the middle.
 *
 * @param focused whether a remote is on the card, which counts instead on a TV
 */
@Composable
fun BoxScope.MovingPicture(video: Video, focused: Boolean) {
    if (LocalIsTv.current) {
        if (focused && video.moving != null && movingPicturesAllowed()) RestingPicture(video.moving)
        return
    }
    val card = LocalMovingCard.current
    if (card == null || video.moving == null) return
    val moves by remember(card, video.key) { derivedStateOf { card.value == video.key } }
    if (moves) AsyncImage(video.moving, contentDescription = null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
}

@Composable
private fun BoxScope.RestingPicture(url: String) {
    val rests by produceState(false) {
        delay(REST_MS)
        value = true
    }
    if (rests) AsyncImage(url, contentDescription = null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
}
