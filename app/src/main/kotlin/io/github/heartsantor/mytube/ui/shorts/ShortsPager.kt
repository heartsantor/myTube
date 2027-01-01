package io.github.heartsantor.mytube.ui.shorts

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.player.ReminderCard
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The key of the page behind the last Short. It changes with the list, so that new ones take its place. */
private fun lastPageKey(count: Int) = "last$count"

@Composable
internal fun ShortsPager(model: ShortsViewModel, videos: List<Video>, settings: Settings, covered: Boolean) {
    // The same keys as on a remote, for a tablet with a keyboard.
    val hasKeys = LocalIsTv.current || LocalConfiguration.current.keyboard == Configuration.KEYBOARD_QWERTY
    val players = model.players
    val pages by players.pages.collectAsStateWithLifecycle()
    val currentId by model.currentId.collectAsStateWithLifecycle()
    val endless by model.endless.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val ui = remember { ShortsUi() }

    val list by rememberUpdatedState(videos)
    val hasLastPage by rememberUpdatedState(endless)
    val pager = remember(model) {
        PagerState(model.startIndex(videos)) { list.size + if (hasLastPage) 1 else 0 }
    }
    LifecycleStartEffect(model, covered) {
        ui.boost = ShortsBoost.OFF
        if (!covered) model.resume()
        onStopOrDispose { model.rest() }
    }

    val dragged by pager.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(model, pager) {
        snapshotFlow {
            // Right after a change of the list only the layout knows which Short is on the screen.
            val key = pager.layoutInfo.visiblePagesInfo.find { it.index == pager.currentPage }?.key
            val index = if (key == lastPageKey(list.size)) list.size else list.indexOfFirst { it.id == key }
            if (dragged || index < 0) null else list to index
        }.filterNotNull().distinctUntilChanged().collect { (videos, index) -> model.show(videos, index) }
    }

    val focus = remember { ShortsFocus() }
    var focusInside by remember { mutableStateOf(false) }

    fun turn(by: Int) {
        val target = pager.currentPage + by
        if (pager.isScrollInProgress || target !in 0..<pager.pageCount) return
        // The buttons of this page can no longer be reached when it is gone.
        if (focusInside) focus.picture.request()
        scope.launch { pager.animateScrollToPage(target) }
    }

    val rounds = pages[currentId]?.rounds ?: 0
    LaunchedEffect(currentId, rounds) {
        if (rounds == 0 || !settings.shortsPlayNext) return@LaunchedEffect
        snapshotFlow { pager.isScrollInProgress }.first { !it }
        // Nobody is carried away from what they are reading.
        if (ui.sheet == null && pager.currentPage < pager.pageCount - 1) turn(1) else players.seekTo(0)
    }
    LaunchedEffect(currentId) {
        ui.sheet = null
        ui.boost = ShortsBoost.OFF
        ui.scrubMs = -1
    }
    val failed = pages[currentId]?.error != null
    val reminder by model.reminder.collectAsStateWithLifecycle()
    // The message about an error and the reminder take the focus themselves.
    val answering = failed || reminder != null
    LaunchedEffect(ui.sheet, answering) { if (hasKeys && ui.sheet == null && !answering) focus.picture.request() }
    BackHandler(ui.clear || ui.panel != null) { if (ui.panel != null) ui.sheet = null else ui.clear = false }

    var onPicture by remember { mutableStateOf(false) }
    fun onKey(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        val first = event.nativeKeyEvent.repeatCount == 0
        fun seekBy(ms: Long) = pages[currentId]?.player?.let {
            players.seekTo((it.currentPosition + ms).coerceIn(0, it.duration.coerceAtLeast(0)))
        }
        // Behind the last Short there is nothing to pause, only "Try again".
        fun confirm() = if (currentId == null) model.loadMore() else players.togglePlay()
        when (event.key) {
            Key.MediaPlayPause -> if (first) confirm()
            Key.MediaPlay -> if (currentId != null) players.play()
            Key.MediaPause -> players.pause()
            Key.MediaNext -> if (first) turn(1)
            Key.MediaPrevious -> if (first) turn(-1)
            Key.MediaFastForward -> seekBy(SEEK_STEP_MS)
            Key.MediaRewind -> seekBy(-SEEK_STEP_MS)
            else -> {
                // Between the buttons and in the comments the keys do what they always do.
                if (!onPicture || ui.panel != null) return false
                // Until the page has come to rest, the focus could land on a button that is about to go.
                if (pager.isScrollInProgress) return true
                when (event.key) {
                    Key.DirectionDown, Key.PageDown, Key.ChannelDown -> turn(1)
                    Key.DirectionUp, Key.PageUp, Key.ChannelUp -> turn(-1)
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.Spacebar -> if (first) confirm()
                    Key.DirectionRight -> if (ui.clear) ui.clear = false else focus.buttons.request()
                    Key.DirectionLeft -> if (!focus.channel.request()) return false
                    Key.Menu -> ui.sheet = ShortsSheet.MENU
                    else -> return false
                }
            }
        }
        return true
    }

    BoxWithConstraints(
        Modifier.fillMaxSize().then(
            // A screen reader on a phone would only stumble over it.
            if (!hasKeys) Modifier
            else Modifier
                .onFocusChanged {
                    onPicture = it.isFocused
                    focusInside = it.hasFocus
                }
                .onKeyEvent(::onKey)
                .focusRequester(focus.picture)
                .focusable(),
        ),
    ) {
        val pageWidth = maxWidth
        val pageHeight = maxHeight
        val frame = if (pageWidth > pageHeight) PanelFrame.Side(pageWidth) else PanelFrame.Below(pageHeight)
        val open = remember { Animatable(0f) }
        LaunchedEffect(ui.panel != null) { open.animateTo(if (ui.panel != null) 1f else 0f, tween(PANEL_MS)) }
        val top = with(LocalDensity.current) { WindowInsets.safeDrawing.getTop(this).toFloat() }

        VerticalPager(
            pager,
            // While there is something to read, the picture moves into what is left of the page.
            Modifier.fillMaxSize().graphicsLayer {
                when (frame) {
                    is PanelFrame.Side -> translationX = -frame.width.toPx() / 2 * open.value
                    is PanelFrame.Below -> {
                        val small = (size.height - frame.height.toPx() - top) / size.height
                        val scale = 1 - (1 - small) * open.value
                        scaleX = scale
                        scaleY = scale
                        translationY = top * open.value
                        transformOrigin = TransformOrigin(0.5f, 0f)
                    }
                }
            },
            beyondViewportPageCount = 1,
            userScrollEnabled = ui.panel == null && !ui.scrubbing,
            key = { videos.getOrNull(it)?.id ?: lastPageKey(videos.size) },
        ) { index ->
            val video = videos.getOrNull(index)
            if (video == null) MoreShorts(model, R.string.shorts_no_more)
            else {
                val page = pages[video.id]
                val shape = page?.shape ?: USUAL_SHAPE
                ShortPageContent(
                    video = page?.video ?: video,
                    page = page,
                    current = video.id == currentId,
                    layout = remember(pageWidth, pageHeight, shape) { shortsLayout(pageWidth.value, pageHeight.value, shape) },
                    settings = settings,
                    ui = ui,
                    model = model,
                    focus = focus,
                    onNext = if (index + 1 < pager.pageCount) ({ turn(1) }) else null,
                    onPrevious = if (index > 0) ({ turn(-1) }) else null,
                )
            }
        }
        pages[currentId]?.let { page ->
            ShortsPanel(page, ui, model, frame, open)
            if (ui.sheet == ShortsSheet.MENU) ShortsMenu(page, model, ui, settings)
        }
        val leave = LocalActions.current.back
        reminder?.let { ReminderCard(it, model::answer, onClose = { model.answer(null); leave() }) }
    }
}

internal const val PANEL_MS = 240
private const val SEEK_STEP_MS = 5_000L
