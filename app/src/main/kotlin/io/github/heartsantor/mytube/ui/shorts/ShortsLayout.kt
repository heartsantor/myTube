package io.github.heartsantor.mytube.ui.shorts

import androidx.compose.runtime.Immutable

/** The shape nearly all Shorts have. */
internal const val USUAL_SHAPE = 9f / 16f

/** Texts need at least so much room to stand next to the picture. */
private const val MIN_SIDE = 200f

/** Losing more of the picture than this would be noticed. */
private const val MAX_CUT = 0.2f

/** How a Short lies on its page. All sizes are in dp. */
@Immutable
internal data class ShortsLayout(
    val pageWidth: Float,
    val pageHeight: Float,
    /** The part of the page for the picture, which is always in the middle. */
    val width: Float = pageWidth,
    val height: Float = pageHeight,
    /** The picture covers its part completely and loses a little at two edges. */
    val fills: Boolean = false,
    /** Wide screens: texts and buttons stand next to the picture instead of on it. */
    val beside: Boolean = false,
    /** So much of the picture is cut off on the left and on the right, and at the top and at the bottom. */
    val cutX: Float = 0f,
    val cutY: Float = 0f,
) {
    /** What is free on either side of the picture. */
    val side get() = (pageWidth - width) / 2
}

/** @param shape width of the picture divided by its height */
internal fun shortsLayout(pageWidth: Float, pageHeight: Float, shape: Float): ShortsLayout {
    val page = ShortsLayout(pageWidth, pageHeight)
    if ((pageWidth - pageHeight * USUAL_SHAPE) / 2 >= MIN_SIDE) {
        val width = minOf(pageHeight * shape, pageWidth - 2 * MIN_SIDE)
        return page.copy(width = width, height = width / shape, beside = true)
    }
    val pageShape = pageWidth / pageHeight
    if (1 - minOf(shape / pageShape, pageShape / shape) > MAX_CUT) return page
    return page.copy(
        fills = true,
        cutX = maxOf(0f, pageHeight * shape - pageWidth) / 2,
        cutY = maxOf(0f, pageWidth / shape - pageHeight) / 2,
    )
}
