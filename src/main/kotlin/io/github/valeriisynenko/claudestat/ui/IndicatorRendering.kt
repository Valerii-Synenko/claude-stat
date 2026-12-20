package io.github.valeriisynenko.claudestat.ui

import io.github.valeriisynenko.claudestat.ClaudeStatBundle

/** Turns an [IndicatorView] into painted segments: `label [bar] N%`, `label —`, or `ctx ⚙` when not connected. */
internal fun segmentsOf(v: IndicatorView, display: BarDisplay = v.display): List<Segment> {
    val out = ArrayList<Segment>()
    if (v.notConnected) {
        out += Segment.Text("${v.label} ${ClaudeStatBundle.message("widget.context.notConnected")}")
        return out
    }
    out += Segment.Text(v.label)
    val p = v.percent
    if (p == null) {
        out += Segment.Text(ClaudeStatBundle.message("widget.context.none"))
    } else {
        val color = WidgetColors.at(v.colorPosition)
        if (display.bar) out += Segment.Bar(p, color, display.style)
        if (display.percent || !display.bar) out += Segment.Text("$p%", if (v.colored) color else null)
    }
    if (v.warnOthers) out += Segment.Text(ClaudeStatBundle.message("widget.context.warnOthers"), WidgetColors.at(1.0))
    v.staleAge?.let { out += Segment.Text(ClaudeStatBundle.message("widget.stale.suffix", it)) }
    return out
}
