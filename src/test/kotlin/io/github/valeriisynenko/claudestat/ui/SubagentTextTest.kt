package io.github.valeriisynenko.claudestat.ui

import io.github.valeriisynenko.claudestat.data.AgentRights
import io.github.valeriisynenko.claudestat.data.AgentUsage
import io.github.valeriisynenko.claudestat.data.SubagentInfo
import io.github.valeriisynenko.claudestat.logic.TokenUsage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class SubagentTextTest {
    private val now = Instant.parse("2026-12-10T12:00:00Z")
    private val start = Instant.parse("2026-12-10T11:50:00Z")

    private fun agent(
        byModel: Map<String, TokenUsage> = mapOf("claude-opus-5-5" to TokenUsage(input = 1_000_000)),
        tools: Map<String, Int> = emptyMap(),
        name: String = "Implement Task 7",
        metaModel: String? = null,
        finished: Boolean = true,
        background: Boolean = false,
        rights: AgentRights = AgentRights.BuiltIn,
        end: Instant = start.plusSeconds(252),
    ) = SubagentInfo(
        id = "a1", name = name, agentType = "general-purpose", metaModel = metaModel, background = background, finished = finished,
        usage = AgentUsage(byModel, tools, start, end), rights = rights, startedAt = start,
    )

    @Test
    fun headerIsCountOnly() {
        val unknown = agent(byModel = mapOf("claude-foo-9" to TokenUsage(input = 1)))
        assertEquals("Subagents (3)", SubagentText.header(listOf(agent(), agent(), unknown)))
    }

    @Test
    fun hiddenRowsAreLeftOut() {
        val html = SubagentText.detailsHtml(agent(), now, SubagentRows(cost = false, rights = false))
        assertFalse(html, html.contains("~$4.00"))
        assertFalse(html, html.contains("built-in: standard tool set"))
        assertTrue(html, html.contains("Opus 5.5"))
        assertTrue(html, html.contains("4 min 12 s"))
    }

    @Test
    fun modelFromTranscriptBeatsMeta() = assertEquals("Opus 5.5", SubagentText.model(agent(metaModel = "sonnet")))

    @Test
    fun modelFallsBackToMeta() = assertEquals("Sonnet", SubagentText.model(agent(byModel = emptyMap(), metaModel = "sonnet")))

    @Test
    fun noModelIsNull() = assertNull(SubagentText.model(agent(byModel = emptyMap())))

    @Test
    fun costKnownAndDetails() {
        val html = SubagentText.detailsHtml(agent(), now)
        assertTrue(html, html.contains("~$4.00"))
        assertTrue(html, html.contains("1M"))
        assertTrue(html, html.contains("4 min 12 s"))
        assertTrue(html, html.contains("✓ finished"))
        assertTrue(html, html.contains("built-in: standard tool set"))
    }

    @Test
    fun unknownPriceShowsDash() {
        val html = SubagentText.detailsHtml(agent(byModel = mapOf("claude-foo-9" to TokenUsage(input = 5))), now)
        assertTrue(html, html.contains("—"))
        assertTrue(html, html.contains("price unknown for claude-foo-9"))
        assertNull(SubagentText.cost(agent(byModel = mapOf("claude-foo-9" to TokenUsage(input = 5)))))
    }

    @Test
    fun usedTopSixPlusRest() {
        val tools = mapOf("Read" to 14, "Edit" to 6, "Bash" to 5, "Grep" to 3, "Glob" to 2, "Write" to 1, "Agent" to 1, "Skill" to 1)
        val html = SubagentText.detailsHtml(agent(tools = tools), now)
        assertTrue(html, html.contains("Read ×14, Edit ×6, Bash ×5, Grep ×3, Glob ×2, Agent ×1 +2"))
    }

    @Test
    fun runningTimeUntilNow() {
        val html = SubagentText.detailsHtml(agent(finished = false, background = true, end = start.plusSeconds(30)), now)
        assertTrue(html, html.contains("10 min 0 s (running)"))
        assertTrue(html, html.contains("running · background"))
        assertTrue(SubagentText.running(agent(finished = false)))
    }

    @Test
    fun rightsCustomWithMode() {
        val html = SubagentText.detailsHtml(agent(rights = AgentRights.Custom(listOf("Read", "Grep"), "plan")), now)
        assertTrue(html, html.contains("Read, Grep · plan"))
        val inherit = SubagentText.detailsHtml(agent(rights = AgentRights.Custom(null, null)), now)
        assertTrue(inherit, inherit.contains("all tools (inherited)"))
        val unknown = SubagentText.detailsHtml(agent(rights = AgentRights.Unknown), now)
        assertTrue(unknown, unknown.contains("unknown"))
    }

    @Test
    fun nameIsEscaped() {
        val html = SubagentText.detailsHtml(agent(tools = mapOf("<b>&" to 1)), now)
        assertFalse(html, html.contains("<b>&"))
        assertTrue(html, html.contains("&lt;b&gt;&amp;"))
    }
}
