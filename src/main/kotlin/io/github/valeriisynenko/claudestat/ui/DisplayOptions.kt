package io.github.valeriisynenko.claudestat.ui

/** How each status bar indicator is drawn: a bar, a percentage, or both (at least one is on). */
data class BarDisplay(val bar: Boolean = true, val percent: Boolean = true)

/** Which rows the Context Window details show. Explanatory notes (stale, waiting, ⚠) are always shown. */
data class ContextRows(
    val session: Boolean = true,
    val full: Boolean = true,
    val tokens: Boolean = true,
    val model: Boolean = true,
    val cost: Boolean = true,
    val updated: Boolean = true,
)
