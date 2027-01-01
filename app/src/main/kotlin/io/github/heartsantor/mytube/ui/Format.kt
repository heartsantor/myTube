package io.github.heartsantor.mytube.ui

import android.content.res.Resources
import android.icu.text.CompactDecimalFormat
import android.icu.text.MeasureFormat
import android.icu.text.MeasureFormat.FormatWidth
import android.icu.text.RelativeDateTimeFormatter
import android.icu.text.RelativeDateTimeFormatter.Direction
import android.icu.text.RelativeDateTimeFormatter.RelativeUnit
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.annotation.PluralsRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalResources
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.model.Video
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import java.util.Locale

fun formatDuration(totalSec: Long): String {
    val h = totalSec / 3600
    val m = totalSec % 3600 / 60
    val s = totalSec % 60
    return buildString(8) {
        if (h > 0) append(h).append(':')
        if (h > 0 && m < 10) append('0')
        append(m).append(':')
        if (s < 10) append('0')
        append(s)
    }
}

fun formatMillis(ms: Long): String = formatDuration(ms.coerceAtLeast(0) / 1000)

/** Making these takes longer than drawing a card. ICU formatters must not be shared between threads. */
private class Formatters(val locale: Locale) {
    /** The short form shortens the words for thousand and hundred thousand in Bangla so much that nobody knows them. */
    val count: CompactDecimalFormat = CompactDecimalFormat.getInstance(
        locale,
        if (locale.language == "bn") CompactDecimalFormat.CompactStyle.LONG else CompactDecimalFormat.CompactStyle.SHORT,
    )
    val age: RelativeDateTimeFormatter = RelativeDateTimeFormatter.getInstance(locale)
}

private val formatters = ThreadLocal<Formatters>()

private fun formattersFor(locale: Locale): Formatters =
    formatters.get()?.takeIf { it.locale == locale } ?: Formatters(locale).also(formatters::set)

/** 1234567 becomes "1.2M", or the matching form in the user's language. */
fun formatCount(count: Long, locale: Locale = Locale.getDefault()): String = formattersFor(locale).count.format(count)

/** "3 days ago". */
fun formatAge(at: Long, now: Long = System.currentTimeMillis(), locale: Locale = Locale.getDefault()): String {
    val minutes = (now - at).coerceAtLeast(0) / 60_000
    val hours = minutes / 60
    val days = hours / 24
    val (amount, unit) = when {
        hours < 1 -> minutes.coerceAtLeast(1) to RelativeUnit.MINUTES
        days < 1 -> hours to RelativeUnit.HOURS
        days < 7 -> days to RelativeUnit.DAYS
        days < 30 -> days / 7 to RelativeUnit.WEEKS
        days < 365 -> days / 30 to RelativeUnit.MONTHS
        else -> days / 365 to RelativeUnit.YEARS
    }
    return formattersFor(locale).age.format(amount.toDouble(), Direction.LAST, unit)
}

/** "1 hr, 20 min". */
fun formatSpan(ms: Long, width: FormatWidth = FormatWidth.SHORT): String {
    // A few seconds are more than nothing.
    val minutes = if (ms > 0) (ms / 60_000).coerceAtLeast(1) else 0
    val hours = Measure(minutes / 60, MeasureUnit.HOUR)
    val rest = Measure(minutes % 60, MeasureUnit.MINUTE)
    val format = MeasureFormat.getInstance(Locale.getDefault(), width)
    return when {
        minutes < 60 -> format.formatMeasures(rest)
        minutes % 60 == 0L -> format.formatMeasures(hours)
        else -> format.formatMeasures(hours, rest)
    }
}

/** "Jan 1, 2027". */
fun formatDate(at: Long): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withOwnDigits().format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))

fun formatDateTime(at: Long): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withOwnDigits().format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))

/** Without this a date has Latin digits in every language, next to numbers that do not. */
fun DateTimeFormatter.withOwnDigits(): DateTimeFormatter = withDecimalStyle(DecimalStyle.of(locale))

fun formatSpeed(speed: Float): String = "%.2f".format(Locale.ROOT, speed).trimEnd('0').trimEnd('.') + "×"

/** The name of a language from its code, such as "bn". */
fun formatLanguage(code: String): String = Locale.forLanguageTag(code).displayName.replaceFirstChar(Char::uppercase)

fun formatBitrate(bitsPerSecond: Int): String = "%.1f Mbps".format(Locale.ROOT, bitsPerSecond / 1e6)

/** "1.2M likes". Plural forms are chosen by the number a reader sees; anything above thousands counts as "other". */
private fun Resources.counted(@PluralsRes plurals: Int, count: Long): String =
    getQuantityString(plurals, count.coerceAtMost(1000).toInt(), formatCount(count))

@Composable
fun counted(@PluralsRes plurals: Int, count: Long): String = LocalResources.current.counted(plurals, count)

/** "1.2M views · 3 days ago", "340 watching" or when it starts. */
@Composable
fun videoMeta(video: Video): String {
    val resources = LocalResources.current
    return remember(video, resources) {
        val count = video.views.takeIf { it >= 0 }?.let { resources.counted(if (video.isLive) R.plurals.watching else R.plurals.views, it) }
        val date = video.publishedAt
        when {
            video.isLive -> listOfNotNull(count)
            video.isUpcoming && date != null -> listOf(resources.getString(R.string.starts_at, formatDateTime(date)))
            else -> listOfNotNull(count, date?.let(::formatAge) ?: video.publishedText)
        }.joinToString(" · ")
    }
}
