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
)

enum class LimitKind { FIVE_HOUR, SEVEN_DAY }

/** Pure text/tooltip formatting for the status bar widgets. All UI strings come from the bundle. */
object WidgetText {
    private const val MAX_OTHERS = 5

    fun context(
        current: SessionSnapshot?,
        others: List<SessionSnapshot>,
        othersOver: List<SessionSnapshot>,
        s: ColorStops,
        now: Instant,
        bridge: BridgeStatus,
        overridden: Boolean,
    ): IndicatorView {
        val label = message("widget.context.label")
        if (bridge != BridgeStatus.CONNECTED) {
            return IndicatorView(label, null, 0.0, false, false, null, false, true, html(listOf(esc(message("tooltip.notConnected")))))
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
            tooltipHtml = contextTable(current, percent, others, othersOver, s, now, overridden),
        )
    }

    private fun contextTable(
        current: SessionSnapshot?,
        percent: Int?,
        others: List<SessionSnapshot>,
        othersOver: List<SessionSnapshot>,
        s: ColorStops,
        now: Instant,
        overridden: Boolean,
    ): String {
        val parts = ArrayList<String>()
        val title = "<b>${esc(message("tooltip.context.title"))}</b><br>"
        if (current == null) {
            parts += title + esc(message("tooltip.noSession"))
        } else {
            parts += title + esc(displayName(current, now))
            val rows = ArrayList<Pair<String, String>>()
            rows += message("tooltip.full") to (percent?.let { dot(colorPosition(it, s)) + esc("$it%") } ?: esc(message("widget.context.none")))
            if (current.contextTokens != null && current.contextWindowSize != null) {
                rows += message("tooltip.tokens") to esc("${tokens(current.contextTokens)} / ${tokens(current.contextWindowSize)}")
            }
            current.modelName?.takeIf { it.isNotBlank() }?.let { rows += message("tooltip.model") to esc(it) }
            rows += message("tooltip.updated.label") to esc(ago(current.updatedAt, now))
            parts += table(rows)
            if (percent == null) parts += "<br><i>${esc(message("tooltip.waiting"))}</i>"
            if (isStale(current.updatedAt, now)) parts += "<br><i>${esc(staleNote(current.updatedAt, now))}</i>"
        }
        val shownOthers = others.filter { it.contextPercent != null }.take(MAX_OTHERS)
        if (shownOthers.isNotEmpty()) {
            val overIds = othersOver.mapTo(HashSet()) { it.sessionId }
            val lines = shownOthers.joinToString("<br>") { o ->
                val mark = if (o.sessionId in overIds) esc(message("widget.context.warnOthers")) + " " else ""
                mark + esc("${displayName(o, now)} — ${clamp(o.contextPercent!!)}%")
            }
            parts += "<hr><b>${esc(message("tooltip.others.header"))}</b><br>$lines"
        }
        if (overridden) parts += "<hr><i>${esc(message("tooltip.override"))}</i>"
        return "<html>" + parts.joinToString("") + "</html>"
    }

    fun limit(kind: LimitKind, w: LimitWindow?, updatedAt: Instant?, s: ColorStops, now: Instant): IndicatorView {
        val (labelKey, titleKey) = when (kind) {
            LimitKind.FIVE_HOUR -> "widget.fiveHour.label" to "tooltip.limit.fiveHour"
            LimitKind.SEVEN_DAY -> "widget.sevenDay.label" to "tooltip.limit.sevenDay"
        }
        val percent = w?.usedPercent?.let(::clamp)
        val stale = w != null && updatedAt != null && isStale(updatedAt, now)
        val title = "<b>${esc(message(titleKey))}</b>"
        val body = if (w == null || percent == null) {
            "<br>" + esc(message("tooltip.noData"))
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
            tooltipHtml = "<html>$title$body</html>",
        )
    }

    /** Session name, or "Unnamed session · 5 min ago" when Claude Code reported none. */
    private fun displayName(snap: SessionSnapshot, now: Instant): String =
        snap.sessionName?.takeIf { it.isNotBlank() }
            ?: message("tooltip.unnamed", resetsIn(Duration.between(snap.updatedAt, now)))

    private fun staleNote(t: Instant, now: Instant): String = message("tooltip.stale", resetsIn(Duration.between(t, now)))

    private fun ago(t: Instant, now: Instant): String = message("tooltip.updated.value", resetsIn(Duration.between(t, now)))

    private fun dot(position: Double): String =
        "<font color='#${ColorUtil.toHex(WidgetColors.at(position))}'>\u25CF</font>&nbsp;"

    /** Two-column table: muted keys, aligned values. Values must already be escaped HTML. */
    private fun table(rows: List<Pair<String, String>>): String {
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


    private fun html(lines: List<String>): String = "<html>" + lines.joinToString("<br>").replace("<br><hr><br>", "<hr>") + "</html>"
}
