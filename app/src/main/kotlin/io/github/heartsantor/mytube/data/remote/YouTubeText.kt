package io.github.heartsantor.mytube.data.remote

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlin.math.roundToLong

/**
 * Reads the numbers and dates in YouTube's texts.
 *
 * All answers are requested in British English, whatever the language of the app is, so that there
 * is only one form to understand. The screens format the results in the user's language.
 */
internal object YouTubeText {
    private val COUNT = Regex("""(\d[\d.,]*)\s*(k|thousand|m|million|bn|b|billion)?\b""", RegexOption.IGNORE_CASE)
    private val AGO = Regex("""(\d+)\s*(sec|min|hr|hour|day|wk|week|mo|yr|year)[a-z]*\s+ago""", RegexOption.IGNORE_CASE)
    private val PLANNED = Regex("""\d{2}/\d{2}/\d{4}, \d{2}:\d{2}""")

    /** September is "Sept" in British English, but "Sep" in Java. */
    private val DAY = Regex("""(?:updated on|Joined) (\d{1,2} [A-Z][a-z]{2})t? (\d{4})""", RegexOption.IGNORE_CASE)
    private val DURATION = Regex("""(?:(\d+):)?(\d{1,2}):(\d{2})""")
    private val PLANNED_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy, HH:mm", Locale.ROOT)
    private val DAY_FORMAT = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

    private const val SECOND = 1_000L
    private const val MINUTE = 60 * SECOND
    private const val HOUR = 60 * MINUTE
    private const val DAY_MS = 24 * HOUR

    /** "1,219 views", "4.2k watching" and "21.5 million subscribers". -1 when there is no number. */
    fun count(text: String?): Long {
        if (text == null) return -1
        val (digits, unit) = COUNT.find(text)?.destructured
            ?: return if (text.startsWith("No ", ignoreCase = true)) 0 else -1
        val factor = when (unit.lowercase().take(1)) {
            "k", "t" -> 1_000
            "m" -> 1_000_000
            "b" -> 1_000_000_000
            else -> 1
        }
        // A point only separates decimals in front of a unit. Everywhere else it is part of the sentence.
        val number = digits.replace(",", "").let { if (factor == 1) it.substringBefore('.') else it }
        // 4.1 times a million is a little less than 4100000.
        return ((number.toDoubleOrNull() ?: return -1) * factor).roundToLong()
    }

    /**
     * The moment meant by "8 days ago", "Streamed 1 yr ago", "Premieres 02/01/2027, 15:30",
     * "Updated yesterday" or "Last updated on 23 Dec 2026". Null for any other text.
     */
    fun date(text: String?, now: Long): Long? {
        if (text == null) return null
        AGO.find(text)?.destructured?.let { (amount, unit) ->
            val length = when (unit.lowercase()) {
                "sec" -> SECOND
                "min" -> MINUTE
                "hr", "hour" -> HOUR
                "day" -> DAY_MS
                "wk", "week" -> 7 * DAY_MS
                "mo" -> 30 * DAY_MS
                else -> 365 * DAY_MS
            }
            return now - (amount.toLongOrNull() ?: return null) * length
        }
        return try {
            PLANNED.find(text)?.let { LocalDateTime.parse(it.value, PLANNED_FORMAT).toInstant(ZoneOffset.UTC).toEpochMilli() }
                ?: DAY.find(text)?.destructured?.let { (day, year) ->
                    // At noon it is the same day nearly everywhere on earth.
                    LocalDate.parse("$day $year", DAY_FORMAT).toEpochDay() * DAY_MS + 12 * HOUR
                }
                ?: when (text) {
                    "Updated yesterday" -> now - DAY_MS
                    "Updated today" -> now
                    else -> null
                }
        } catch (_: DateTimeParseException) {
            null
        }
    }

    /** "1:02:03" in seconds, null when it is not a duration. */
    fun duration(text: String?): Long? {
        val (h, m, s) = DURATION.matchEntire(text?.trim() ?: return null)?.destructured ?: return null
        return (h.toLongOrNull() ?: 0) * 3600 + m.toLong() * 60 + s.toLong()
    }
}
