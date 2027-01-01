package io.github.heartsantor.mytube.widget

import android.content.Context
import android.graphics.Bitmap
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.transformations
import coil3.size.Precision
import coil3.size.Scale
import coil3.toBitmap
import coil3.transform.Transformation

/** A picture for what other processes draw: notifications and the home screen. Null when it cannot be loaded. */
suspend fun loadPicture(context: Context, url: String?, width: Int, height: Int, vararg transformations: Transformation): Bitmap? {
    val request = ImageRequest.Builder(context)
        .data(url ?: return null)
        .size(width, height)
        .scale(Scale.FILL)
        .precision(Precision.EXACT)
        .allowHardware(false)
        .transformations(*transformations)
        .build()
    return (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
}
