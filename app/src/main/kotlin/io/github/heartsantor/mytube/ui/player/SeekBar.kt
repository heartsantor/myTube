package io.github.heartsantor.mytube.ui.player

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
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
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Size as CoilSize
import coil3.toBitmap
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.remote.SkipSegment
import io.github.heartsantor.mytube.model.Chapter
import io.github.heartsantor.mytube.ui.formatMillis
import kotlinx.coroutines.delay
import org.schabi.newpipe.extractor.stream.Frameset

private val PreviewWidth = 176.dp

/** Seek bar with chapters, colored segments and picture previews. Works by touch and with a remote. */
@Composable
fun SeekBar(
    clock: PlayerClock,
    segments: List<SkipSegment>,
    chapters: List<Chapter>,
    frames: Frameset?,
    stepMs: Long,
    onSeek: (Long) -> Unit,
    onInteraction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val duration = clock.durationMs
    var scrub by remember { mutableStateOf<Long?>(null) }
    val seek by rememberUpdatedState(onSeek)
    val interact by rememberUpdatedState(onInteraction)
    val shown = scrub ?: clock.positionMs
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val accent = MaterialTheme.colorScheme.primary
    val label = stringResource(R.string.seek_bar)

    // With a remote, several presses move the thumb and only the last one seeks.
    var keyTarget by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(keyTarget) {
        val target = keyTarget ?: return@LaunchedEffect
        delay(500)
        seek(target)
        keyTarget = null
        scrub = null
    }

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(32.dp)
            .semantics {
                contentDescription = label
                stateDescription = formatMillis(shown)
                progressBarRangeInfo = ProgressBarRangeInfo(shown.toFloat(), 0f..duration.toFloat().coerceAtLeast(1f))
                setProgress { seek(it.toLong()); true }
            }
            .onKeyEvent { event ->
                val direction = when (event.key) {
                    Key.DirectionLeft -> -1
                    Key.DirectionRight -> 1
                    else -> return@onKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown && duration > 0) {
                    interact()
                    val target = ((keyTarget ?: clock.positionMs) + direction * stepMs).coerceIn(0, duration)
                    keyTarget = target
                    scrub = target
                }
                true
            }
            .focusable(interactionSource = interaction)
            .pointerInput(duration) {
                if (duration <= 0) return@pointerInput
                fun at(x: Float) = (x / size.width * duration).toLong().coerceIn(0, duration)
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    scrub = at(down.position.x)
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        interact()
                        if (!change.pressed) {
                            scrub?.let(seek)
                            break
                        }
                        scrub = at(change.position.x)
                        change.consume()
                    }
                    scrub = null
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Canvas(Modifier.fillMaxWidth().height(if (focused || scrub != null) 8.dp else 4.dp)) {
            if (duration <= 0) {
                drawRoundRect(Color.White.copy(alpha = 0.3f), cornerRadius = CornerRadius(size.height))
                return@Canvas
            }
            fun x(ms: Long) = (ms.toFloat() / duration * size.width).coerceIn(0f, size.width)
            fun bar(from: Long, to: Long, color: Color) =
                drawRect(color, Offset(x(from), 0f), Size(x(to) - x(from), size.height))
            bar(0, duration, Color.White.copy(alpha = 0.28f))
            bar(0, clock.bufferedMs, Color.White.copy(alpha = 0.35f))
            bar(0, shown, accent)
            segments.forEach { bar(it.startMs, it.endMs, Color(it.category.color)) }
            chapters.drop(1).forEach {
                drawRect(Color.Black, Offset(x(it.startMs) - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height))
            }
        }
        if (duration > 0) {
            val fraction = shown.toFloat() / duration
            val thumb = if (focused || scrub != null) 20.dp else 13.dp
            Canvas(Modifier.offset(x = maxWidth * fraction - thumb / 2).size(thumb)) {
                drawCircle(accent)
                if (focused) drawCircle(Color.White, radius = size.minDimension / 4)
            }
            if (scrub != null) {
                val left = (maxWidth * fraction - PreviewWidth / 2).coerceIn(0.dp, (maxWidth - PreviewWidth).coerceAtLeast(0.dp))
                Preview(
                    shown, frames, chapters,
                    Modifier.align(Alignment.BottomStart).offset(x = left, y = (-36).dp)
                        // Grows upwards, out of the bar's own height.
                        .wrapContentHeight(Alignment.Bottom, unbounded = true)
                        .width(PreviewWidth),
                )
            }
        }
    }
}

@Composable
private fun Preview(positionMs: Long, frames: Frameset?, chapters: List<Chapter>, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.85f)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (frames != null) FramePreview(frames, positionMs)
        val chapter = chapters.lastOrNull { it.startMs <= positionMs }?.title
        Text(
            listOfNotNull(formatMillis(positionMs), chapter).joinToString(" · "),
            Modifier.padding(6.dp),
            color = Color.White,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/** YouTube packs the previews into sheets of many small pictures; this draws the matching one. */
@Composable
private fun FramePreview(frames: Frameset, positionMs: Long) {
    val context = LocalContext.current
    val perSheet = frames.framesPerPageX * frames.framesPerPageY
    val frame = (positionMs / frames.durationPerFrame).toInt().coerceIn(0, (frames.totalCount - 1).coerceAtLeast(0))
    val url = frames.urls.getOrNull(frame / perSheet) ?: return
    val sheet by produceState<Bitmap?>(null, url) {
        val request = ImageRequest.Builder(context).data(url).size(CoilSize.ORIGINAL).allowHardware(false).build()
        value = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
    }
    Canvas(Modifier.fillMaxWidth().height(PreviewWidth * frames.frameHeight / frames.frameWidth)) {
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
