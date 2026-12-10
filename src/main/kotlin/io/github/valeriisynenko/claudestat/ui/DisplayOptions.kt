package io.github.valeriisynenko.claudestat.ui

/** How each status bar indicator is drawn: a bar, a percentage, or both (at least one is on). */
data class BarDisplay(val bar: Boolean = true, val percent: Boolean = true)

/**
 * Optional rows of the Context Window details. The session name, "Updated" and explanatory notes
 * (stale, waiting, ⚠) are always shown.
 */
data class ContextRows(
    val full: Boolean = true,
    val tokens: Boolean = true,
    val model: Boolean = true,
    val cost: Boolean = true,
    val subagents: Boolean = true,
)
