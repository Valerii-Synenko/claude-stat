package io.github.valeriisynenko.claudestat.ui

import com.intellij.openapi.util.text.StringUtil
import com.intellij.ui.ColorUtil
import com.intellij.util.ui.UIUtil
import io.github.valeriisynenko.claudestat.ClaudeStatBundle.message
import io.github.valeriisynenko.claudestat.bridge.BridgeStatus
import io.github.valeriisynenko.claudestat.data.LimitWindow
import io.github.valeriisynenko.claudestat.data.SessionSnapshot
import io.github.valeriisynenko.claudestat.logic.ColorStops
import io.github.valeriisynenko.claudestat.logic.colorPosition
import io.github.valeriisynenko.claudestat.logic.formatAge
import io.github.valeriisynenko.claudestat.logic.isStale
import java.nio.file.Path
import java.time.Duration
import java.time.Instant

/** What one status bar indicator (ctx, 5h or 7d) shows. */
data class IndicatorView(
    val label: String,
    /** Clamped to 0..100; null → the widget shows "—". */
    val percent: Int?,
    /** Palette position 0 (green) … 3 (red). */
    val colorPosition: Double,
    /** Percent text uses the bar colour (percent ≥ yellow stop). */
    val colored: Boolean,
    val stale: Boolean,
    val staleAge: String?,
    val warnOthers: Boolean,
    val notConnected: Boolean,
    val tooltipHtml: String,
    /** Popup header, e.g. "Context Window" or "5-hour limit". */
    val title: String,
    val display: BarDisplay = BarDisplay(),
    /** The shown session's `subagents/` directory when the Subagents row is on; null hides the section. */
    val subagentsDir: Path? = null,
    /** Where custom agent definitions live, project first. */
    val agentDirs: List<Path> = emptyList(),
    /** Which rows a subagent's details popup shows. */
    val subagentRows: SubagentRows = SubagentRows(),
)

enum class LimitKind { FIVE_HOUR, SEVEN_DAY }

/** Pure text/tooltip formatting for the status bar widgets. All UI strings come from the bundle. */
object WidgetText {

    fun context(
        current: SessionSnapshot?,
        others: List<SessionSnapshot>,
        othersOver: List<SessionSnapshot>,
        s: ColorStops,
        now: Instant,
        bridge: BridgeStatus,
        overridden: Boolean,
        rows: ContextRows = ContextRows(),
    ): IndicatorView {
        val label = message("widget.context.label")
        if (bridge != BridgeStatus.CONNECTED) {
            return IndicatorView(
                label, null, 0.0, false, false, null, false, true,
                tooltipHtml = "<html>" + esc(message("tooltip.notConnected")) + "</html>",
                title = message("tooltip.context.title"),
            )
        }
        val percent = current?.contextPercent?.let(::clamp)
        val stale = current != null && isStale(current.updatedAt, now)
        return IndicatorView(
            label = label,
            percent = percent,
            colorPosition = colorPosition(percent, s),
            colored = percent != null && percent >= s.yellow,
            stale = stale,
            staleAge = if (stale) formatAge(Duration.between(current!!.updatedAt, now)) else null,
            warnOthers = othersOver.isNotEmpty(),
            notConnected = false,
            tooltipHtml = contextTable(current, percent, othersOver, s, now, overridden, rows),
            title = message("tooltip.context.title"),
        )
    }

    private fun contextTable(
        current: SessionSnapshot?,
        percent: Int?,
        othersOver: List<SessionSnapshot>,
        s: ColorStops,
        now: Instant,
        overridden: Boolean,
        show: ContextRows,
    ): String {
        val parts = ArrayList<String>()
        if (current == null) {
            parts += esc(message("tooltip.noSession"))
        } else {
            parts += "<center>${esc(displayName(current, now))}</center><br>"
            val rows = ArrayList<Pair<String, String>>()
            if (show.full) {
                rows += message("tooltip.full") to (percent?.let { dot(colorPosition(it, s)) + esc("$it%") } ?: esc(message("widget.context.none")))
            }
            if (show.tokens && current.contextTokens != null && current.contextWindowSize != null) {
                rows += message("tooltip.tokens") to esc("${tokens(current.contextTokens)} / ${tokens(current.contextWindowSize)}")
            }
            if (show.model) current.modelName?.takeIf { it.isNotBlank() }?.let { rows += message("tooltip.model") to esc(it) }
            if (show.cost) current.costUsd?.let { rows += message("tooltip.cost") to esc(cost(it)) }
            rows += message("tooltip.updated.label") to esc(ago(current.updatedAt, now))
            if (rows.isNotEmpty()) parts += table(rows)
            if (percent == null) parts += "<br><i>${esc(message("tooltip.waiting"))}</i>"
            if (isStale(current.updatedAt, now)) parts += "<br><i>${esc(staleNote(current.updatedAt, now))}</i>"
        }
        if (othersOver.isNotEmpty()) {
            parts += "<br>" + esc(message("widget.context.warnOthers") + " " + message("tooltip.othersHigh", s.yellow))
        }
        if (overridden) parts += "<br><i>${esc(message("tooltip.override"))}</i>"
        return "<html>" + parts.joinToString("") + "</html>"
    }

    fun limit(kind: LimitKind, w: LimitWindow?, updatedAt: Instant?, s: ColorStops, now: Instant): IndicatorView {
        val (labelKey, titleKey) = when (kind) {
            LimitKind.FIVE_HOUR -> "widget.fiveHour.label" to "tooltip.limit.fiveHour"
            LimitKind.SEVEN_DAY -> "widget.sevenDay.label" to "tooltip.limit.sevenDay"
        }
        val percent = w?.usedPercent?.let(::clamp)
        val stale = w != null && updatedAt != null && isStale(updatedAt, now)
        val body = if (w == null || percent == null) {
            esc(message("tooltip.noData"))
        } else {
            val rows = ArrayList<Pair<String, String>>()
            rows += message("tooltip.used") to dot(colorPosition(percent, s)) + esc("$percent%")
            rows += message("tooltip.resets") to esc(message("tooltip.resets.value", resetsIn(Duration.between(now, w.resetsAt))))
            updatedAt?.let { rows += message("tooltip.updated.label") to esc(ago(it, now)) }
            table(rows) + if (stale) "<br><i>${esc(staleNote(updatedAt!!, now))}</i>" else ""
        }
        return IndicatorView(
            label = message(labelKey),
            percent = percent,
            colorPosition = colorPosition(percent, s),
            colored = percent != null && percent >= s.yellow,
            stale = stale,
            staleAge = if (stale) formatAge(Duration.between(updatedAt, now)) else null,
            warnOthers = false,
            notConnected = false,
            tooltipHtml = "<html>$body</html>",
            title = message(titleKey),
        )
    }

    /** Session name, or "Unnamed session · 5 min ago" when Claude Code reported none. */
    private fun displayName(snap: SessionSnapshot, now: Instant): String =
        snap.sessionName?.takeIf { it.isNotBlank() }
            ?: message("tooltip.unnamed", resetsIn(Duration.between(snap.updatedAt, now)))

    private fun staleNote(t: Instant, now: Instant): String = message("tooltip.stale", resetsIn(Duration.between(t, now)))

    /** API-price estimate, formatted like Air's session list: "~$48.69". */
    fun cost(usd: Double): String = "~$" + String.format(java.util.Locale.US, "%.2f", usd)

    private fun ago(t: Instant, now: Instant): String = message("tooltip.updated.value", resetsIn(Duration.between(t, now)))

    private fun dot(position: Double): String =
        "<font color='#${ColorUtil.toHex(WidgetColors.at(position))}'>\u25CF</font>&nbsp;"

    /** Two-column table: muted keys, aligned values. Values must already be escaped HTML. */
    internal fun table(rows: List<Pair<String, String>>): String {
        val muted = ColorUtil.toHex(UIUtil.getContextHelpForeground())
        return "<table cellpadding='0' cellspacing='0'>" + rows.joinToString("") { (k, v) ->
            "<tr><td valign='top' nowrap><font color='#$muted'>${esc(k)}</font>&nbsp;&nbsp;&nbsp;&nbsp;</td><td>$v</td></tr>"
        } + "</table>"
    }

    /** 880000 → "880k", 1000000 → "1M", 1500000 → "1.5M". */
    fun tokens(n: Long): String = when {
        n >= 1_000_000 -> trim(n / 1_000_000.0) + "M"
        n >= 1_000 -> trim(n / 1_000.0) + "k"
        else -> n.toString()
    }

    private fun trim(v: Double): String {
        val r = Math.round(v * 10) / 10.0
        return if (r == Math.floor(r)) r.toLong().toString() else r.toString()
    }

    /** Bundle-formatted coarse duration: "1h 12m", "4d", "5m". Negative durations are treated as zero. */
    fun resetsIn(d: Duration): String {
        val x = if (d.isNegative) Duration.ZERO else d
        return when {
            x.toDays() >= 1 -> message("duration.days", x.toDays())
            x.toHours() >= 1 -> message("duration.hoursMinutes", x.toHours().toString(), x.toMinutesPart().toString())
            else -> message("duration.minutes", x.toMinutes().toString())
        }
    }

    private fun clamp(p: Int): Int = p.coerceIn(0, 100)

    private fun esc(s: String): String = StringUtil.escapeXmlEntities(s)


}
