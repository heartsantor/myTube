package io.github.heartsantor.mytube.ui.shorts

import android.util.TypedValue
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import coil3.compose.AsyncImage
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.settings.Settings
import io.github.heartsantor.mytube.model.Video
import io.github.heartsantor.mytube.model.YouTubeIds
import io.github.heartsantor.mytube.player.ShortPage
import io.github.heartsantor.mytube.player.ShortsPlayers
import io.github.heartsantor.mytube.ui.LocalActions
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.player.captionStyle
import io.github.heartsantor.mytube.ui.player.rememberPlayerClock
import kotlinx.coroutines.delay

/** One Short with everything that lies on it. */
@Composable
internal fun ShortPageContent(
    video: Video,
    /** Null until it has a player. */
    page: ShortPage?,
    current: Boolean,
    layout: ShortsLayout,
    settings: Settings,
    ui: ShortsUi,
    model: ShortsViewModel,
    focus: ShortsFocus,
    onNext: (() -> Unit)?,
    onPrevious: (() -> Unit)?,
) {
    val isTv = LocalIsTv.current
    val players = model.players
    val error = page?.error?.takeIf { current }
    val clock = if (current && page != null) rememberPlayerClock(page.player, if (page.hasPicture) POSITION_EVERY_MS else 0) else null
    val like = rememberLike(video)
    val thumbs = remember { ThumbBurst() }
    val swipes = rememberSwipes(video, page, ui, players)
    val controls = current && ui.panel == null && !ui.clear && !ui.scrubbing && error == null

    Box(
        Modifier.fillMaxSize().clipToBounds()
            .then(if (current && !isTv) Modifier.pointerInput(swipes) { detectShortsSwipes(LINE_TOUCH_HEIGHT, swipes) } else Modifier)
            .then(if (current && page?.playing == true && error == null) Modifier.keepScreenOn() else Modifier),
    ) {
        Box(Modifier.size(layout.width.dp, layout.height.dp).align(Alignment.Center)) {
            if (page != null) ShortVideo(page.player, layout, settings)
            Thumbnail(video, visible = page?.hasPicture != true)
        }
        if (current && !isTv) Taps(video, page, ui, players, onNext, onPrevious) { at ->
            thumbs.add(at)
            like.rate(true)
        }

        AnimatedVisibility(
            // A remote would otherwise find the buttons of the next page below those of this one.
            controls || (!current && !isTv && !ui.clear), Modifier.matchParentSize(),
            enter = fadeIn(tween(150)), exit = fadeOut(tween(150)),
        ) {
            Box(Modifier.fillMaxSize()) {
                if (!layout.beside) Shade()
                val side = if (layout.beside) Modifier.width(layout.side.dp) else Modifier
                ShortsInfo(
                    video, page?.details, layout.beside, focus,
                    Modifier.align(Alignment.BottomStart).then(side).padding(end = if (layout.beside) 16.dp else BUTTONS_WIDTH),
                )
                Box(Modifier.align(Alignment.BottomEnd).then(side)) {
                    ShortsButtons(
                        video, page?.details, like, settings, ui, layout.pageHeight, focus,
                        Modifier.padding(horizontal = if (layout.beside) 12.dp else 4.dp),
                    )
                }
            }
        }
        if (!current) return@Box

        ThumbsInTheAir(thumbs)
        if (error != null) ShortsErrorMessage(error, players::retry, onNext, Modifier.align(Alignment.Center))
        else {
            val paused = page != null && page.hasPicture && !page.playing && !ui.scrubbing
            PausedSign(paused, Modifier.align(Alignment.Center))
            if (isWaiting(page == null || page.loading)) {
                CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White, strokeWidth = 3.dp)
            }
            TopSigns(page, paused, ui, model, settings, Modifier.align(Alignment.TopCenter))
        }
        if (clock != null && !video.isLive) ShortsProgress(clock, ui, players, Modifier.align(Alignment.BottomCenter))
        if (ui.clear && ui.panel == null) ShowAllButton({ ui.clear = false }, Modifier.align(Alignment.BottomEnd))
    }
}

@Composable
private fun rememberSwipes(video: Video, page: ShortPage?, ui: ShortsUi, players: ShortsPlayers): ShortsSwipes {
    val openChannel = LocalActions.current.openChannel
    val player by rememberUpdatedState(page?.player)
    val channelId by rememberUpdatedState(video.channelId)
    return remember(ui, players) {
        object : ShortsSwipes {
            override fun onScrub(at: Float): Boolean {
                val duration = player?.duration ?: 0
                if (duration <= 0) return false
                ui.scrubMs = (duration * at.coerceIn(0f, 1f)).toLong()
                players.scrub(ui.scrubMs)
                return true
            }

            override fun onScrubEnd(finished: Boolean) {
                players.finishScrub(ui.scrubMs.takeIf { finished && it >= 0 })
                ui.scrubMs = -1
            }

            override fun onSwipeLeft() {
                if (ui.panel == null && channelId.isNotEmpty()) openChannel(channelId)
            }
        }
    }
}

/** What fingers do on the picture. The same can be done with buttons or in the menu. */
@Composable
private fun Taps(
    video: Video,
    page: ShortPage?,
    ui: ShortsUi,
    players: ShortsPlayers,
    onNext: (() -> Unit)?,
    onPrevious: (() -> Unit)?,
    onLike: (Offset) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val playing by rememberUpdatedState(page?.playing == true && page.hasPicture && !video.isLive)
    val like by rememberUpdatedState(onLike)
    val taps = remember(ui, players) {
        object : ShortsTaps {
            override fun onTap() = players.togglePlay()

            override fun onQuickTap(at: Offset) {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                like(at)
            }

            override fun onHold(): Boolean {
                if (!playing || ui.boost == ShortsBoost.LOCKED) return false
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                ui.boost = ShortsBoost.HELD
                players.holdSpeed(true)
                return true
            }

            override fun onHoldDown() {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                ui.boost = ShortsBoost.LOCKED
            }

            override fun onRelease() {
                if (ui.boost != ShortsBoost.HELD) return
                ui.boost = ShortsBoost.OFF
                players.holdSpeed(false)
            }
        }
    }
    val pauseLabel = stringResource(if (page?.playing == true) R.string.pause else R.string.play)
    val nextLabel = stringResource(R.string.shorts_next)
    val previousLabel = stringResource(R.string.shorts_previous)
    Box(
        Modifier.fillMaxSize()
            .pointerInput(taps) { detectShortsTaps(scope, taps) }
            .semantics {
                contentDescription = video.title
                onClick(pauseLabel) { players.togglePlay(); true }
                customActions = listOfNotNull(
                    onNext?.let { CustomAccessibilityAction(nextLabel) { it(); true } },
                    onPrevious?.let { CustomAccessibilityAction(previousLabel) { it(); true } },
                )
            },
    )
}

/** Lies over the video until that has something to show, so nothing ever flashes black. */
@Composable
private fun Thumbnail(video: Video, visible: Boolean) {
    val alpha by animateFloatAsState(if (visible) 1f else 0f, if (visible) snap() else tween(120), label = "thumbnail")
    // Opened by a link, only the id is known, and this address works for every video. It stays when a better one
    // becomes known, because the page would be black until that is loaded.
    val address = remember(video.id) { video.thumbnail ?: YouTubeIds.pictureUrl(video.id) }
    if (!visible && alpha == 0f) return
    AsyncImage(
        address,
        contentDescription = null,
        Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }.background(Color.Black),
        contentScale = ContentScale.Crop,
    )
}

@OptIn(UnstableApi::class)
@Composable
private fun ShortVideo(player: Player, layout: ShortsLayout, settings: Settings) {
    val isTv = LocalIsTv.current
    AndroidView(
        factory = { context ->
            // Weak TV boxes need the faster surface, and there nothing but the page itself moves.
            val view = if (isTv) PlayerView(context).apply { useController = false }
            else LayoutInflater.from(context).inflate(R.layout.short_video, FrameLayout(context), false) as PlayerView
            view.apply {
                isFocusable = false
                descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                setKeepContentOnPlayerReset(true)
            }
        },
        update = { view ->
            view.player = player
            view.resizeMode = if (layout.fills) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
            view.subtitleView?.apply {
                setApplyEmbeddedStyles(false)
                setStyle(settings.captionStyle())
                setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, CAPTION_SP * settings.subtitleScale)
                // Above the texts of the page, and away from what is cut off.
                setBottomPaddingFraction(if (layout.beside) SubtitleView.DEFAULT_BOTTOM_PADDING_FRACTION else CAPTION_BOTTOM)
                val density = resources.displayMetrics.density
                val x = ((layout.cutX + 12) * density).toInt()
                val y = (layout.cutY * density).toInt()
                setPadding(x, y, x, y)
            }
        },
        onRelease = { it.player = null },
        modifier = Modifier.fillMaxSize(),
    )
}

/** White texts can be read on it, whatever the picture is. */
@Composable
private fun Shade() = Box(
    Modifier.fillMaxSize().background(
        Brush.verticalGradient(
            0f to Color.Black.copy(alpha = 0.35f),
            0.15f to Color.Transparent,
            0.55f to Color.Transparent,
            0.8f to Color.Black.copy(alpha = 0.45f),
            1f to Color.Black.copy(alpha = 0.7f),
        ),
    ),
)

/** A short wait is not worth a sign; it would only flicker. */
@Composable
private fun isWaiting(loading: Boolean): Boolean {
    var long by remember { mutableStateOf(false) }
    LaunchedEffect(loading) {
        if (loading) delay(500)
        long = loading
    }
    return long && loading
}

private const val POSITION_EVERY_MS = 50L
private const val CAPTION_SP = 17f
private const val CAPTION_BOTTOM = 0.3f

/** Thicker than the line itself, so a finger finds it. */
private val LINE_TOUCH_HEIGHT = 48.dp
