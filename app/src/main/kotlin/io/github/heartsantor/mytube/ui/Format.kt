package io.github.heartsantor.mytube.ui

import android.icu.text.CompactDecimalFormat
import java.util.Locale

fun formatDuration(totalSec: Long): String {
    val h = totalSec / 3600
    val m = totalSec % 3600 / 60
    val s = totalSec % 60
    return if (h > 0) "%d:%02d:%02d".format(Locale.ROOT, h, m, s) else "%d:%02d".format(Locale.ROOT, m, s)
}

fun formatMillis(ms: Long): String = formatDuration(ms.coerceAtLeast(0) / 1000)

/** 1234567 becomes "1.2M", or the matching form in the user's language. */
fun formatCount(count: Long, locale: Locale = Locale.getDefault()): String =
    CompactDecimalFormat.getInstance(locale, CompactDecimalFormat.CompactStyle.SHORT).format(count)

fun formatSpeed(speed: Float): String = "%.2f".format(Locale.ROOT, speed).trimEnd('0').trimEnd('.') + "×"

fun formatBitrate(bitsPerSecond: Int): String = "%.1f Mbps".format(Locale.ROOT, bitsPerSecond / 1e6)
