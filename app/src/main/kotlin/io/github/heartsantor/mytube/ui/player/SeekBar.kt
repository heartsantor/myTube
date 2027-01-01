package io.github.heartsantor.mytube.ui.player

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Size as CoilSize
import coil3.toBitmap
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.remote.SkipSegment
import io.github.heartsantor.mytube.model.Chapter
import io.github.heartsantor.mytube.player.LoopRange
import io.github.heartsantor.mytube.player.PlaybackController
import io.github.heartsantor.mytube.ui.LocalContainer
import io.github.heartsantor.mytube.ui.LocalIsTv
import io.github.heartsantor.mytube.ui.formatMillis
import kotlin.math.abs
import kotlinx.coroutines.delay
import org.schabi.newpipe.extractor.stream.Frameset

private val TouchHeight = 30.dp
private val PreviewWidth = 168.dp

private val HighlightColor = Color(0xFFFF1684)

/** Above this distance from the bar the finger moves the position ten times slower. */
private val FineDistance = 72.dp

/** What the bar shows besides the position. */
@Immutable
data class SeekMarks(
    val segments: List<SkipSegment> = emptyList(),
    val chapters: List<Chapter> = emptyList(),
    val frames: Frameset? = null,
    /** How often each part is watched, from 0 to 1, in equal steps. */
    val heat: List<Float> = emptyList(),
    val mostReplayedMs: LongRange? = null,
    val loop: LoopRange? = null,
    /** The point most people have come for. */
    val highlightMs: Long? = null,
)

/**
 * The position in the video, with chapters, colored segments and preview pictures. It is moved by dragging
 * and not by a tap, because a stray touch would lose the place. A remote moves it with left and right.
 *
 * @param atEdge lies on the lower edge of the picture instead of the middle of its touch area
 * @param active false leaves only a thin line that cannot be touched
 */
@Composable
fun SeekBar(
    clock: PlayerClock,
    marks: SeekMarks,
    ui: PlayerUi,
    stepMs: Long,
    modifier: Modifier = Modifier,
    atEdge: Boolean = false,
    active: Boolean = true,
) {
    val controller = LocalContainer.current.playback
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val scrubbing = ui.scrubMs != null
    var dropped by remember { mutableStateOf(false) }

    // With a remote, several presses move the handle and only the last one seeks.
    var keyTarget by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(keyTarget) {
        val target = keyTarget ?: return@LaunchedEffect
        delay(500)
        controller.finishScrub(target)
        keyTarget = null
        ui.scrubMs = null
    }
    DisposableEffect(controller) {
        onDispose {
            // The bar can disappear under the finger, for example when the next video starts.
            if (ui.scrubMs != null) controller.cancelScrub()
            ui.scrubMs = null
        }
    }

    val control = when {
        !active -> Modifier
        LocalIsTv.current -> Modifier
            .onKeyEvent { event ->
                val direction = when (event.key) {
                    Key.DirectionLeft -> -1
                    Key.DirectionRight -> 1
                    else -> return@onKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown && clock.durationMs > 0) {
                    ui.touch()
                    val target = ((keyTarget ?: clock.positionMs) + direction * stepMs).coerceIn(0, clock.durationMs)
                    keyTarget = target
                    ui.scrubMs = target
                    controller.scrub(target)
                }
                true
            }
            .focusable(interactionSource = interaction)
        else -> Modifier.pointerInput(clock) { detectScrub(clock, ui, controller, haptics) { dropped = it } }
    }

    // A video runs from left to right in every language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(modifier.fillMaxWidth().height(TouchHeight).seekSemantics(clock, ui, enabled = active, controller.player::seekTo).then(control)) {
            Bar(clock, marks, ui, atEdge, active, emphasized = scrubbing || focused)
            val shown = ui.scrubMs
            if (shown != null) {
                val left = (maxWidth * clock.fraction(shown) - PreviewWidth / 2).coerceIn(0.dp, (maxWidth - PreviewWidth).coerceAtLeast(0.dp))
                Preview(
                    shown, marks, dropped,
                    Modifier.align(Alignment.BottomStart).offset(x = left, y = (-34).dp)
                        // Grows upwards, out of the bar's own height.
                        .wrapContentHeight(Alignment.Bottom, unbounded = true)
                        .width(PreviewWidth),
                )
            }
        }
    }
}

@Composable
private fun Modifier.seekSemantics(clock: PlayerClock, ui: PlayerUi, enabled: Boolean, onSeek: (Long) -> Unit): Modifier {
    if (!enabled) return this
    val label = stringResource(R.string.seek_bar)
    return semantics {
        val shown = ui.scrubMs ?: clock.positionMs
        contentDescription = label
        stateDescription = formatMillis(shown)
        progressBarRangeInfo = ProgressBarRangeInfo(shown.toFloat(), 0f..clock.durationMs.toFloat().coerceAtLeast(1f))
        setProgress { onSeek(it.toLong()); true }
    }
}

/** @param onDropped tells whether releasing now would change nothing */
private suspend fun PointerInputScope.detectScrub(
    clock: PlayerClock,
    ui: PlayerUi,
    controller: PlaybackController,
    haptics: HapticFeedback,
    onDropped: (Boolean) -> Unit,
) = awaitEachGesture {
    val down = awaitFirstDown()
    val duration = clock.durationMs
    val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
    if (start == null || duration <= 0) return@awaitEachGesture

    val origin = clock.positionMs
    val perPixel = duration.toFloat() / size.width
    val snap = (12.dp.toPx() * perPixel).toLong()
    var target = (start.position.x * perPixel).toLong().coerceIn(0, duration)
    var hasLeft = false
    var dropped = false
    var finished = false
    ui.scrubMs = target
    controller.scrub(target)
    try {
        finished = drag(start.id) { change ->
            change.consume()
            // The next video has begun under the finger.
            if (ui.scrubMs == null) return@drag
            ui.touch()
            val moved = (change.position.x - change.previousPosition.x) * perPixel
            val fine = -change.position.y > FineDistance.toPx()
            target = (target + (if (fine) moved / 10 else moved).toLong()).coerceIn(0, duration)

            val atOrigin = abs(target - origin) < snap && !fine
            if (!atOrigin) hasLeft = true
            val dropsNow = hasLeft && atOrigin
            if (dropsNow != dropped) {
                dropped = dropsNow
                onDropped(dropped)
                if (dropped) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            }
            val shown = if (dropped) origin else target
            ui.scrubMs = shown
            controller.scrub(shown)
        }
    } finally {
        // Also when the bar goes away under the finger.
        if (finished && !dropped) controller.finishScrub(target) else controller.cancelScrub()
        ui.scrubMs = null
        onDropped(false)
    }
}

@Composable
private fun Bar(clock: PlayerClock, marks: SeekMarks, ui: PlayerUi, atEdge: Boolean, active: Boolean, emphasized: Boolean) {
    val accent = MaterialTheme.colorScheme.primary
    val grown by animateFloatAsState(if (emphasized) 1f else 0f, tween(100), label = "grown")
    val handle by animateFloatAsState(if (active) 1f else 0f, tween(150), label = "handle")
    Canvas(Modifier.fillMaxSize()) {
        val thickness = (if (atEdge && !active) 2.dp else 3.dp + 1.dp * grown).toPx()
        val middle = if (atEdge) size.height - thickness / 2 else size.height / 2
        val duration = clock.durationMs
        if (duration <= 0) {
            drawRect(Color.White.copy(alpha = 0.3f), Offset(0f, middle - thickness / 2), Size(size.width, thickness))
            return@Canvas
        }
        val shown = ui.scrubMs ?: clock.positionMs
        if (emphasized && marks.heat.size > 1) drawHeat(marks.heat, middle - thickness)

        val starts = listOf(0L) + marks.chapters.map { it.startMs }.filter { it in 1_000..<duration - 1_000 }
        starts.forEachIndexed { i, from ->
            val to = starts.getOrElse(i + 1) { duration }
            val touched = emphasized && starts.size > 1 && shown in from..<to
            val height = if (touched) thickness * 2 else thickness
            val gap = if (i < starts.lastIndex) 2.dp.toPx() else 0f
            fun part(a: Long, b: Long, color: Color) {
                val left = clock.fraction(maxOf(a, from)) * size.width
                val right = (clock.fraction(minOf(b, to)) * size.width).coerceAtMost(clock.fraction(to) * size.width - gap)
                if (right > left) drawRect(color, Offset(left, middle - height / 2), Size(right - left, height))
            }
            part(from, to, Color.White.copy(alpha = 0.3f))
            part(from, clock.bufferedMs, Color.White.copy(alpha = 0.35f))
            part(from, shown, accent)
            marks.segments.forEach { part(it.startMs, it.endMs, Color(it.category.color)) }
            marks.loop?.let { part(it.startMs, it.endMs, Color.White) }
        }
        marks.highlightMs?.let {
            val width = 3.dp.toPx()
            drawRect(HighlightColor, Offset(clock.fraction(it) * size.width - width / 2, middle - thickness * 1.5f), Size(width, thickness * 3))
        }
        if (handle > 0f) {
            // On the edge of the picture the lower half lies over the page below.
            drawCircle(accent, radius = (6.dp + 3.dp * grown).toPx() * handle, center = Offset(clock.fraction(shown) * size.width, middle))
        }
    }
}

/** A hill where many people watch again. */
private fun DrawScope.drawHeat(heat: List<Float>, bottom: Float) {
    val height = 26.dp.toPx()
    val step = size.width / (heat.size - 1)
    val path = Path().apply {
        moveTo(0f, bottom)
        heat.forEachIndexed { i, value -> lineTo(i * step, bottom - value.coerceIn(0f, 1f) * height) }
        lineTo(size.width, bottom)
        close()
    }
    drawPath(path, Color.White.copy(alpha = 0.4f))
}

@Composable
private fun Preview(positionMs: Long, marks: SeekMarks, dropped: Boolean, modifier: Modifier) {
    Column(modifier, Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
        if (marks.frames != null) FramePreview(marks.frames, positionMs)
        val chapter = marks.chapters.lastOrNull { it.startMs <= positionMs }?.title
        val shadow = MaterialTheme.typography.labelLarge.copy(shadow = Shadow(Color.Black, blurRadius = 6f))
        if (marks.mostReplayedMs?.contains(positionMs) == true) Text(stringResource(R.string.most_replayed), color = Color.White, style = shadow, maxLines = 1)
        if (chapter != null) Text(chapter, color = Color.White, style = shadow, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Text(
            if (dropped) stringResource(R.string.release_to_cancel) else formatMillis(positionMs),
            color = Color.White, style = shadow, fontSize = 16.sp, maxLines = 1,
        )
    }
}

/** YouTube packs the previews into sheets of many small pictures; this draws the matching one. */
@Composable
private fun FramePreview(frames: Frameset, positionMs: Long) {
    val context = LocalContext.current
    val perSheet = frames.framesPerPageX * frames.framesPerPageY
    val frame = (positionMs / frames.durationPerFrame.coerceAtLeast(1)).toInt().coerceIn(0, (frames.totalCount - 1).coerceAtLeast(0))
    val url = frames.urls.getOrNull(frame / perSheet) ?: return
    val sheet by produceState<Bitmap?>(null, url) {
        val request = ImageRequest.Builder(context).data(url).size(CoilSize.ORIGINAL).allowHardware(false).build()
        value = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
    }
    val portrait = frames.frameHeight > frames.frameWidth
    val width = if (portrait) 62.dp else PreviewWidth
    val shape = RoundedCornerShape(8.dp)
    Box(Modifier.clip(shape).background(Color.Black).border(2.dp, Color.White, shape)) {
        Canvas(Modifier.size(width, width * frames.frameHeight / frames.frameWidth)) {
            val bitmap = sheet ?: return@Canvas
            val inSheet = frame % perSheet
            val left = inSheet % frames.framesPerPageX * frames.frameWidth
            val top = inSheet / frames.framesPerPageX * frames.frameHeight
            if (left + frames.frameWidth > bitmap.width || top + frames.frameHeight > bitmap.height) return@Canvas
            drawImage(
                bitmap.asImageBitmap(),
                srcOffset = IntOffset(left, top),
                srcSize = IntSize(frames.frameWidth, frames.frameHeight),
                dstSize = IntSize(size.width.toInt(), size.height.toInt()),
            )
        }
    }
}
