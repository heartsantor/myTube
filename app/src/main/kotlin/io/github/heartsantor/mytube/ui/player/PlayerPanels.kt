package io.github.heartsantor.mytube.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.DraggableState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.model.Chapter
import io.github.heartsantor.mytube.player.PlaybackState
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.components.CardShape
import io.github.heartsantor.mytube.ui.components.LoadingBox
import io.github.heartsantor.mytube.ui.components.LocalMessages
import io.github.heartsantor.mytube.ui.components.MessageBox
import io.github.heartsantor.mytube.ui.components.cardClickable
import io.github.heartsantor.mytube.ui.components.startsFocus
import io.github.heartsantor.mytube.ui.formatMillis

/** The side panel in full screen, or the sheet over the page below the video, which can be pulled down. */
@Composable
fun PlayerPanel(
    panel: Panel,
    state: PlaybackState,
    clock: PlayerClock,
    ui: PlayerUi,
    model: PlayerViewModel,
    modifier: Modifier = Modifier,
    isSheet: Boolean = false,
) {
    val video = state.video ?: return
    val page = remember(model, video.id) { model.page(video.id) }
    val pull = remember { SheetPull { ui.panel = null } }
    val frame = remember(panel, isSheet, video.id) {
        PanelFrame(
            isSheet,
            if (isSheet) Modifier.draggable(DraggableState(pull::move), Orientation.Vertical, onDragStopped = { pull.release(it) }) else Modifier,
            close = { ui.panel = null },
        )
    }
    // Opened again while it was still sliding away, or pulled while the next video took its content away.
    LaunchedEffect(ui.panel, frame) { if (ui.panel != null) pull.reset() }
    val isTv = LocalIsTv.current
    val messages = LocalMessages.current
    val isAsked = state.error != null || state.ended || state.upNext != null || state.stillWatching || state.reminder != null

    // Next to the black of a video the normal background would hardly be seen.
    val colors = MaterialTheme.colorScheme
    val panelColors = remember(colors, isSheet) { if (isSheet) colors else colors.copy(background = colors.surfaceContainer) }
    MaterialTheme(panelColors) {
        Surface(
            modifier.onSizeChanged { pull.height = it.height }.graphicsLayer { translationY = pull.offset },
            shape = if (isSheet) RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp) else RectangleShape,
            color = MaterialTheme.colorScheme.background,
        ) {
            PanelFocus(Triple(panel, video.id, page.comments.replies), free = { isAsked || messages.asks }) {
                Column(
                    Modifier.fillMaxSize().then(if (isSheet) Modifier.nestedScroll(pull) else Modifier)
                        // Some televisions cut off the edges of the picture.
                        .then(if (isTv) Modifier.padding(top = 20.dp, end = 32.dp) else Modifier),
                ) {
                    CompositionLocalProvider(LocalUriHandler provides rememberVideoLinks(onOtherVideo = frame.close)) {
                        key(video.id) { PanelContent(panel, frame, state, clock, ui, page) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.PanelContent(panel: Panel, frame: PanelFrame, state: PlaybackState, clock: PlayerClock, ui: PlayerUi, page: VideoPage) {
    when (panel) {
        Panel.CHAPTERS -> ChaptersPanel(frame, state, clock)
        Panel.COMMENTS -> {
            val chat = state.details?.liveChat
            when {
                chat != null -> ChatPanel(frame, page.chat, stringResource(R.string.live_chat), chat, page.chat::follow)
                // Whether a stream has a chat is only known once its page has loaded.
                state.video?.isLive == true && state.isLoadingDetails -> {
                    PanelHeader(frame, stringResource(R.string.live_chat))
                    LoadingBox()
                }
                else -> CommentsPanel(frame, page)
            }
        }
        Panel.CHAT -> {
            val replay = state.details?.extras?.chatReplay
            // The next video may have started, and not every one has a chat.
            if (replay == null) CommentsPanel(frame, page)
            else ChatPanel(frame, page.chat, stringResource(R.string.watch_chat_replay), replay) { page.chat.replay(it, clock::positionMs) }
        }
        Panel.RELATED -> {
            PanelHeader(frame, stringResource(R.string.related))
            RelatedRows(state, page, Modifier.fillMaxSize(), frame, onPlay = frame.close)
        }
        Panel.QUEUE -> QueuePanel(frame, state, page)
        Panel.DESCRIPTION -> DescriptionPanel(frame, state, page, ui)
        Panel.TRANSCRIPT -> TranscriptPanel(frame, page, clock)
    }
}

@Composable
private fun ChaptersPanel(frame: PanelFrame, state: PlaybackState, clock: PlayerClock) {
    val player = LocalContainer.current.playback.player
    val chapters = state.details?.chapters.orEmpty()
    val current by remember(chapters, clock) { derivedStateOf { chapters.indexAt(clock.positionMs, Chapter::startMs) } }
    val list = rememberLazyListState((current - 1).coerceAtLeast(0))
    val following = remember { mutableStateOf(true) }
    FollowRow(list, current, following)

    PanelHeader(frame, stringResource(R.string.chapters))
    // The next video may have started without having any.
    if (chapters.isEmpty()) return if (state.isLoadingDetails) LoadingBox() else MessageBox(stringResource(R.string.nothing_here))
    LazyColumn(
        Modifier.fillMaxSize().stopsFollowing(following),
        list,
        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 16.dp),
    ) {
        itemsIndexed(chapters, contentType = { _, _ -> "chapter" }) { i, chapter ->
            ChapterRow(chapter, i == current, { player.seekTo(chapter.startMs) }, Modifier.startsFocus(i == current))
        }
    }
}

@Composable
private fun ChapterRow(chapter: Chapter, current: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().cardClickable(CardShape, onClick = onClick)
            .background(if (current) colors.primaryContainer else Color.Transparent)
            .semantics { selected = current }
            .heightIn(min = 56.dp).padding(8.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        if (chapter.thumbnail != null) ChapterPicture(chapter.thumbnail, Modifier.width(112.dp))
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            val content = if (current) colors.onPrimaryContainer else colors.onSurface
            Text(chapter.title, style = MaterialTheme.typography.titleSmall, color = content, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(formatMillis(chapter.startMs), style = MaterialTheme.typography.bodySmall, color = if (current) content else colors.onSurfaceVariant)
        }
    }
}

@Composable
internal fun ChapterPicture(url: String, modifier: Modifier) {
    Box(modifier.aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
        AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}
