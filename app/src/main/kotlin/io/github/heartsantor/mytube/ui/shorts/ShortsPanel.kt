package io.github.heartsantor.mytube.ui.shorts

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.player.ShortPage
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.components.LoadingBox
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.rememberTextLinks
import io.github.heartsantor.mytube.ui.components.withLinkColor
import io.github.heartsantor.mytube.ui.counted
import io.github.heartsantor.mytube.ui.player.CommentsPanel
import io.github.heartsantor.mytube.ui.player.PanelFocus
import io.github.heartsantor.mytube.ui.player.PanelFrame as PlayerPanelFrame
import io.github.heartsantor.mytube.ui.player.PanelHeader
import io.github.heartsantor.mytube.ui.player.htmlText
import io.github.heartsantor.mytube.ui.videoMeta
import kotlinx.coroutines.launch

/** Where comments and the description are. */
internal sealed interface PanelFrame {
    /** Over the lower part, and the picture goes on above. */
    class Below(pageHeight: Dp) : PanelFrame {
        val height = pageHeight * 0.6f
    }

    /** Next to the picture, where a wide screen has room. */
    class Side(pageWidth: Dp) : PanelFrame {
        val width = minOf(400.dp, pageWidth * 0.45f)
    }
}

/** @param open from 0, out of sight, to 1 */
@Composable
internal fun BoxScope.ShortsPanel(
    page: ShortPage,
    ui: ShortsUi,
    model: ShortsViewModel,
    frame: PanelFrame,
    open: Animatable<Float, AnimationVector1D>,
) {
    // The content stays while it slides away.
    var shown by remember { mutableStateOf(ShortsSheet.COMMENTS) }
    ui.panel?.let { shown = it }
    val visible by remember { derivedStateOf { open.value > 0 } }
    if (!visible && ui.panel == null) return

    val close = { ui.sheet = null }
    val scope = rememberCoroutineScope()
    var height by remember { mutableIntStateOf(1) }
    val drag = rememberDraggableState { delta -> scope.launch { open.snapTo((open.value - delta / height).coerceIn(0f, 1f)) } }
    val isSheet = frame is PanelFrame.Below
    val video = page.video
    val panel = remember(video.id, shown, isSheet) {
        PlayerPanelFrame(
            isSheet,
            if (!isSheet) Modifier
            else Modifier.draggable(
                drag,
                Orientation.Vertical,
                onDragStopped = { velocity -> if (open.value < 0.75f || velocity > 1_200f) close() else open.animateTo(1f, tween(PANEL_MS)) },
            ),
            close,
        )
    }
    val place = when (frame) {
        is PanelFrame.Below -> Modifier.align(Alignment.BottomCenter).widthIn(max = 640.dp).fillMaxWidth().height(frame.height)
            .graphicsLayer { translationY = size.height * (1 - open.value) }
        // On the right in every language, because the picture makes room there.
        is PanelFrame.Side -> Modifier.align(AbsoluteAlignment.CenterRight).fillMaxHeight().width(frame.width)
            .graphicsLayer { translationX = size.width * (1 - open.value) }
    }
    Surface(
        place.onSizeChanged { height = it.height },
        shape = if (frame is PanelFrame.Below) RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp) else RoundedCornerShape(0.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        val comments = remember(model, video.id) { model.page(video.id) }
        PanelFocus(Triple(shown, video.id, comments.comments.replies), free = { ui.panel == null }) {
            Column(if (isSheet) Modifier else Modifier.belowStatusBar()) {
                CompositionLocalProvider(LocalUriHandler provides rememberTextLinks({ video.id }, model.players::seekTo)) {
                    key(video.id) {
                        if (shown == ShortsSheet.DESCRIPTION) Description(panel, page) else CommentsPanel(panel, comments)
                    }
                }
            }
        }
    }
}

@Composable
private fun Description(panel: PlayerPanelFrame, page: ShortPage) {
    PanelHeader(panel, stringResource(R.string.description))
    val details = page.details
        ?: return if (page.error == null) LoadingBox() else MessageBox(stringResource(R.string.watch_no_description))
    val scroll = rememberScrollState()
    Column(Modifier.scrolledByKeys(scroll).verticalScroll(scroll).padding(16.dp)) {
        Text(page.video.title, style = MaterialTheme.typography.titleMedium)
        val likes = details.likes.takeIf { it >= 0 }?.let { counted(R.plurals.channel_page_likes, it) }
        Text(
            listOfNotNull(videoMeta(page.video).ifEmpty { null }, likes).joinToString(" · "),
            Modifier.padding(top = 4.dp, bottom = 12.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(remember(details) { htmlText(details.descriptionHtml) }.withLinkColor(), style = MaterialTheme.typography.bodyMedium)
    }
}

/** A long text has nothing in it that could take the focus of a remote, so the keys move it themselves. */
@Composable
private fun Modifier.scrolledByKeys(scroll: ScrollState): Modifier {
    if (!LocalIsTv.current) return this
    val scope = rememberCoroutineScope()
    return onKeyEvent { event ->
        val down = event.key == Key.DirectionDown
        val moves = if (down) scroll.canScrollForward else event.key == Key.DirectionUp && scroll.canScrollBackward
        if (moves && event.type == KeyEventType.KeyDown) {
            scope.launch { scroll.animateScrollBy(scroll.viewportSize / 3f * if (down) 1 else -1) }
        }
        moves
    }.focusable()
}
