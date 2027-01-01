package io.github.heartsantor.mytube.player

import io.github.heartsantor.mytube.data.remote.HeatPoint

/** A hill of the curve is at least this high... */
private const val MIN_SCORE = 0.35f

/** ...stands out from the lowest point before it by this much, and is over once the curve has fallen by [MIN_FALL]. */
private const val MIN_RISE = 0.2f
private const val MIN_FALL = 0.1f

/** Anything closer is reached with one more tap. */
private const val CLEARLY_AHEAD_MS = 15_000L

/**
 * Where the parts begin that many people watch again. Each begins halfway up its hill, because at the top the
 * best is already under way.
 */
internal fun busyParts(heat: List<HeatPoint>): List<Long> {
    val parts = mutableListOf<Long>()
    var lowest = 0
    var top = 0

    fun addHill() {
        val height = heat[top].score
        val rise = height - heat[lowest].score
        if (height < MIN_SCORE || rise < MIN_RISE) return
        parts += (lowest..top).first { heat[it].score >= height - rise / 2 }.let { heat[it].startMs }
    }
    heat.forEachIndexed { i, point ->
        val isOver = heat[top].score - heat[lowest].score >= MIN_RISE && point.score <= heat[top].score - MIN_FALL
        if (isOver) addHill()
        if (isOver || point.score < heat[lowest].score) {
            lowest = i
            top = i
        } else if (point.score > heat[top].score) {
            top = i
        }
    }
    if (heat.isNotEmpty()) addHill()
    return parts
}

/** The next part worth a jump, or null if there is none or it is about to come anyway. */
internal fun nextBusyPart(positionMs: Long, heat: List<HeatPoint>): Long? = busyParts(heat).firstOrNull { it >= positionMs + CLEARLY_AHEAD_MS }
