package io.github.valeriisynenko.claudestat.logic

import java.time.Duration
import java.time.Instant

enum class Severity { NORMAL, WARNING, CRITICAL }

data class Thresholds(val warn: Int, val critical: Int)

fun severityOf(percent: Int?, t: Thresholds): Severity = when {
    percent == null -> Severity.NORMAL
    percent >= t.critical -> Severity.CRITICAL
    percent >= t.warn -> Severity.WARNING
    else -> Severity.NORMAL
}

/** Percent values at which the bar reaches yellow, orange and red. */
data class ColorStops(val yellow: Int, val orange: Int, val red: Int)

enum class Zone { GREEN, YELLOW, ORANGE, RED }

/** Points before [ColorStops.yellow] over which green blends into yellow. */
const val GREEN_BLEND_SPAN = 20

fun zoneOf(percent: Int?, s: ColorStops): Zone = when {
    percent == null -> Zone.GREEN
    percent >= s.red -> Zone.RED
    percent >= s.orange -> Zone.ORANGE
    percent >= s.yellow -> Zone.YELLOW
    else -> Zone.GREEN
}

/**
 * Position on the green(0) → yellow(1) → orange(2) → red(3) palette, piecewise linear between stops.
 * Never NaN: equal or out-of-order stops make the position jump to the higher anchor.
 */
fun colorPosition(percent: Int?, s: ColorStops): Double {
    val p = (percent ?: return 0.0).coerceIn(0, 100).toDouble()
    val anchors = doubleArrayOf((s.yellow - GREEN_BLEND_SPAN).toDouble(), s.yellow.toDouble(), s.orange.toDouble(), s.red.toDouble())
    if (p <= anchors[0]) return 0.0
    for (i in 1..3) {
        val x1 = anchors[i]
        if (p < x1) {
            val x0 = anchors[i - 1]
            val t = if (x1 > x0) ((p - x0) / (x1 - x0)).coerceIn(0.0, 1.0) else 0.0
            return (i - 1) + t
        }
    }
    return 3.0
}

val STALE_AFTER: Duration = Duration.ofMinutes(30)
val OTHER_SESSION_WINDOW: Duration = Duration.ofHours(24)

fun isStale(updatedAt: Instant, now: Instant): Boolean =
    Duration.between(updatedAt, now) >= STALE_AFTER

fun formatAge(d: Duration): String = when {
    d.toDays() >= 1 -> "${d.toDays()}d"
    d.toHours() >= 1 -> "${d.toHours()}h"
    else -> "${maxOf(d.toMinutes(), 0)}m"
}
