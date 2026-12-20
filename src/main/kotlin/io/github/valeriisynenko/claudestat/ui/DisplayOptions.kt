package io.github.valeriisynenko.claudestat.ui

/** Shape of the bar: a horizontal line or a small ring filled clockwise from 12 o'clock. */
enum class BarStyle { LINE, RING }

/** How each status bar indicator is drawn: a bar, a percentage, or both (at least one is on). */
data class BarDisplay(val bar: Boolean = true, val percent: Boolean = true, val style: BarStyle = BarStyle.LINE)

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

/** Optional rows of one subagent's details popup. */
data class SubagentRows(
    val model: Boolean = true,
    val tokens: Boolean = true,
    val cost: Boolean = true,
    val time: Boolean = true,
    val type: Boolean = true,
    val rights: Boolean = true,
    val used: Boolean = true,
    val status: Boolean = true,
)
