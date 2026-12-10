package io.github.valeriisynenko.claudestat.ui

import com.intellij.openapi.util.text.StringUtil
import com.intellij.ui.ColorUtil
import com.intellij.util.ui.UIUtil
import io.github.valeriisynenko.claudestat.ClaudeStatBundle.message
import io.github.valeriisynenko.claudestat.data.AgentRights
import io.github.valeriisynenko.claudestat.data.SubagentInfo
import io.github.valeriisynenko.claudestat.logic.ModelPricing
import io.github.valeriisynenko.claudestat.logic.TokenUsage
import java.time.Duration
import java.time.Instant

/** Texts of the Subagents section and of one subagent's details popup. All UI strings come from the bundle. */
object SubagentText {
    private const val TOP_TOOLS = 6

    /**
     * "Subagents (36) · ~$4.80 of session cost"; the sum covers priced agents only and is left out when none is priced.
     * Checked 2026-12-10: Claude Code's session `cost.total_cost_usd` already includes subagents (session 516256cc:
     * main transcript alone ≈ 66% of it, main + subagents ≈ 87%), so this is a share, not an extra amount.
     */
    fun header(agents: List<SubagentInfo>): String {
        val title = message("subagent.header", agents.size)
        val costs = agents.mapNotNull(::cost)
        if (costs.isEmpty()) return title
        val text = message("subagent.header.cost", title, WidgetText.cost(costs.sum()))
        // Agents that used tokens but have no price are left out of the sum; say so rather than look complete.
        val unpriced = agents.count { cost(it) == null && it.usage.byModel.values.any { u -> u.total > 0 } }
        return if (unpriced == 0) text else message("subagent.header.partial", text, unpriced)
    }

    fun cost(a: SubagentInfo): Double? = ModelPricing.cost(a.usage.byModel)

    /** Models seen in the transcript ("Opus 5.5"), else the `meta.json` alias ("Sonnet"), else null. */
    fun model(a: SubagentInfo): String? {
        if (a.usage.byModel.isNotEmpty()) return a.usage.byModel.keys.joinToString(", ", transform = ModelPricing::displayName)
        return a.metaModel?.takeIf { it.isNotBlank() }?.replaceFirstChar { it.uppercase() }
    }

    fun running(a: SubagentInfo): Boolean = !a.finished

    fun detailsHtml(a: SubagentInfo, now: Instant): String {
        val rows = ArrayList<Pair<String, String>>()
        model(a)?.let { rows += message("tooltip.model") to esc(it) }
        val u = a.usage.byModel.values.fold(TokenUsage()) { x, y -> x + y }
        if (a.usage.byModel.isNotEmpty()) {
            val breakdown = message(
                "subagent.tokens.breakdown",
                WidgetText.tokens(u.input),
                WidgetText.tokens(u.output),
                WidgetText.tokens(u.cacheWrite5m + u.cacheWrite1h),
                WidgetText.tokens(u.cacheRead),
            )
            rows += message("tooltip.tokens") to esc(WidgetText.tokens(u.total)) + "<br>" + muted(esc(breakdown))
            val c = cost(a)
            rows += message("tooltip.cost") to if (c != null) {
                esc(WidgetText.cost(c))
            } else {
                val unknown = a.usage.byModel.keys.filter { ModelPricing.cost(it, u) == null }.joinToString(", ")
                esc("—") + " " + muted(esc(message("subagent.priceUnknown", unknown)))
            }
        }
        a.usage.firstAt?.let { first ->
            val end = if (running(a)) now else a.usage.lastAt ?: first
            val d = duration(Duration.between(first, end))
            rows += message("subagent.time") to esc(if (running(a)) message("subagent.withNote", d, message("subagent.running")) else d)
        }
        rows += message("subagent.type") to esc(listOfNotNull(a.agentType, typeKind(a)).joinToString(" · "))
        rows += message("subagent.rights") to esc(rights(a.rights))
        if (a.usage.toolCounts.isNotEmpty()) rows += message("subagent.used") to esc(used(a.usage.toolCounts))
        val status = message(if (running(a)) "subagent.running" else "subagent.finished") +
            (if (a.background) " · " + message("subagent.background") else "")
        rows += message("subagent.status") to esc(status)
        return "<html>" + WidgetText.table(rows) + "</html>"
    }

    private fun typeKind(a: SubagentInfo): String? = when {
        a.rights == AgentRights.BuiltIn -> message("subagent.type.builtIn")
        a.agentType?.contains(':') == true -> message("subagent.type.plugin")
        a.rights is AgentRights.Custom -> message("subagent.type.custom")
        else -> null
    }

    private fun rights(r: AgentRights): String = when (r) {
        AgentRights.BuiltIn -> message("subagent.rights.builtIn")
        AgentRights.Unknown -> message("subagent.rights.unknown")
        is AgentRights.Custom -> listOfNotNull(
            r.tools?.joinToString(", ")?.takeIf { it.isNotEmpty() } ?: message("subagent.rights.inherit"),
            r.permissionMode,
        ).joinToString(" · ")
    }

    /** "Read ×14, Edit ×6 +2": most-used first (ties by name), at most [TOP_TOOLS]. */
    private fun used(counts: Map<String, Int>): String {
        val sorted = counts.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        val shown = sorted.take(TOP_TOOLS).joinToString(", ") { "${it.key} ×${it.value}" }
        return if (sorted.size > TOP_TOOLS) "$shown +${sorted.size - TOP_TOOLS}" else shown
    }

    /** "4 min 12 s" under an hour, else the coarse "1 h 12 min". */
    private fun duration(d: Duration): String {
        val x = if (d.isNegative) Duration.ZERO else d
        return if (x.toHours() >= 1) {
            WidgetText.resetsIn(x)
        } else {
            message("duration.minutesSeconds", x.toMinutes().toString(), x.toSecondsPart().toString())
        }
    }

    private fun muted(html: String) = "<font color='#${ColorUtil.toHex(UIUtil.getContextHelpForeground())}'>$html</font>"

    private fun esc(s: String): String = StringUtil.escapeXmlEntities(s)
}
