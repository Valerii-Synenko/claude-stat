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

val STALE_AFTER: Duration = Duration.ofMinutes(30)
val OTHER_SESSION_WINDOW: Duration = Duration.ofHours(24)

fun isStale(updatedAt: Instant, now: Instant): Boolean =
    Duration.between(updatedAt, now) >= STALE_AFTER

fun formatAge(d: Duration): String = when {
    d.toDays() >= 1 -> "${d.toDays()}d"
    d.toHours() >= 1 -> "${d.toHours()}h"
    else -> "${maxOf(d.toMinutes(), 0)}m"
}
