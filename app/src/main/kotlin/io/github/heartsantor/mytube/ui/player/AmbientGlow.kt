package io.github.heartsantor.mytube.ui.player

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.PixelCopy
import android.view.SurfaceView
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

private const val EVERY_MS = 1_500L

/** Lets the colors of the picture shine onto the page below it. Only where it is dark enough to be seen. */
@Composable
fun AmbientGlow(surface: SurfaceView?, active: Boolean) {
    val background = MaterialTheme.colorScheme.background
    if (surface == null || background.luminance() > 0.2f) return
    val power = LocalContext.current.getSystemService(PowerManager::class.java)
    var colors by remember { mutableStateOf<ImageBitmap?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(surface, active, lifecycle) {
        if (active) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (!power.isPowerSaveMode) {
                sample(surface)?.let { colors = it }
                delay(EVERY_MS)
            }
        }
    }
    Crossfade(colors, animationSpec = tween(EVERY_MS.toInt() - 200), label = "glow") { bitmap ->
        Canvas(Modifier.fillMaxWidth().height(190.dp)) {
            if (bitmap == null) return@Canvas
            // So few pixels that stretching them blurs the picture by itself.
            drawImage(bitmap, dstSize = IntSize(size.width.toInt(), size.height.toInt()), alpha = 0.4f, filterQuality = FilterQuality.Medium)
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, background)))
        }
    }
}

/** A tiny copy of what the surface shows, or null when it shows nothing. */
private suspend fun sample(surface: SurfaceView): ImageBitmap? = suspendCancellableCoroutine { result ->
    if (!surface.holder.surface.isValid) {
        result.resume(null)
        return@suspendCancellableCoroutine
    }
    val bitmap = Bitmap.createBitmap(8, 5, Bitmap.Config.ARGB_8888)
    try {
        PixelCopy.request(surface, bitmap, { status ->
            if (result.isActive) result.resume(bitmap.asImageBitmap().takeIf { status == PixelCopy.SUCCESS })
        }, Handler(Looper.getMainLooper()))
    } catch (_: IllegalArgumentException) {
        // The surface went away between the check and the request.
        result.resume(null)
    }
}
