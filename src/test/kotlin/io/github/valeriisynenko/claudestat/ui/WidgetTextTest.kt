package io.github.valeriisynenko.claudestat.ui

import io.github.valeriisynenko.claudestat.ClaudeStatBundle
import io.github.valeriisynenko.claudestat.bridge.BridgeStatus
import io.github.valeriisynenko.claudestat.data.LimitWindow
import io.github.valeriisynenko.claudestat.data.SessionSnapshot
import io.github.valeriisynenko.claudestat.logic.Limits
import io.github.valeriisynenko.claudestat.logic.Severity
import io.github.valeriisynenko.claudestat.logic.Thresholds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class WidgetTextTest {
    private val now = Instant.parse("2026-01-02T12:00:00Z")
    private val ctx = Thresholds(70, 85)
    private val lim = Thresholds(75, 90)

    private fun snap(
        id: String,
        pct: Int?,
        name: String? = id,
        at: Instant = now.minusSeconds(60),
        tokens: Long? = null,
        window: Long? = null,
    ) = SessionSnapshot(id, name, "/p", null, "Opus 5.5", pct, window, tokens, null, null, at)

    private fun context(
        current: SessionSnapshot?,
        others: List<SessionSnapshot> = emptyList(),
        over: List<SessionSnapshot> = emptyList(),
        bridge: BridgeStatus = BridgeStatus.CONNECTED,
        overridden: Boolean = false,
    ) = WidgetText.context(current, others, over, ctx, now, bridge, overridden)

    @Test fun normal42() {
        val v = context(snap("a", 42))
        assertEquals("ctx 42%", v.text)
        assertEquals(42, v.percent)
        assertEquals(Severity.NORMAL, v.severity)
        assertFalse(v.stale)
        assertFalse(v.warnOthers)
        assertFalse(v.notConnected)
    }

    @Test fun criticalWithOtherOverThreshold() {
        val other = snap("b", 91, name = "Other one")
        val v = context(snap("a", 88), listOf(other), listOf(other))
        assertEquals(Severity.CRITICAL, v.severity)
        assertTrue(v.warnOthers)
    }

    @Test fun nullPercentShowsDash() {
        val v = context(snap("a", null))
        assertEquals("ctx —", v.text)
        assertEquals(null, v.percent)
    }

    @Test fun noSessionShowsDash() = assertEquals("ctx —", context(null).text)

    @Test fun staleAfterTwoHours() {
        val v = context(snap("a", 42, at = now.minus(Duration.ofHours(2))))
        assertTrue(v.stale)
        assertTrue(v.text, v.text.endsWith("·2h"))
    }

    @Test fun notConnected() {
        val v = context(snap("a", 42), bridge = BridgeStatus.NOT_CONNECTED)
        assertTrue(v.notConnected)
        assertEquals("ctx ⚙", v.text)
    }

    @Test fun percentIsClamped() {
        assertEquals("ctx 100%", context(snap("a", 140)).text)
        assertEquals("ctx 0%", context(snap("a", -5)).text)
    }

    @Test fun limitsSeverities() {
        val l = Limits(
            LimitWindow(94, now.plus(Duration.ofMinutes(72))),
            LimitWindow(18, now.plus(Duration.ofDays(4))),
            now.minusSeconds(60),
        )
        val v = WidgetText.limits(l, lim, now)
        assertEquals(listOf("5h 94%" to Severity.CRITICAL, "7d 18%" to Severity.NORMAL), v.parts)
        assertFalse(v.stale)
        assertTrue(v.tooltipHtml, v.tooltipHtml.contains("1h 12m"))
    }

    @Test fun limitsEmpty() = assertTrue(WidgetText.limits(Limits(null, null, null), lim, now).parts.isEmpty())

    @Test fun tokens() {
        assertEquals("880k", WidgetText.tokens(880_000))
        assertEquals("1M", WidgetText.tokens(1_000_000))
        assertEquals("200k", WidgetText.tokens(200_000))
    }

    @Test fun resetsIn() {
        assertEquals("1h 12m", WidgetText.resetsIn(Duration.ofMinutes(72)))
        assertEquals("4d", WidgetText.resetsIn(Duration.ofDays(4).plusHours(3)))
        assertEquals("5m", WidgetText.resetsIn(Duration.ofMinutes(5)))
    }

    @Test fun tooltipListsOtherSessions() {
        val other = snap("b", 91, name = "Plugin work")
        val v = context(snap("a", 88, tokens = 880_000, window = 1_000_000), listOf(other), listOf(other))
        assertTrue(v.tooltipHtml, v.tooltipHtml.contains("Plugin work"))
        assertTrue(v.tooltipHtml, v.tooltipHtml.contains("91%"))
        assertTrue(v.tooltipHtml, v.tooltipHtml.contains("880k"))
    }

    @Test fun tooltipEscapesNames() {
        val v = context(snap("a", 10, name = "<b>x</b>"))
        assertFalse(v.tooltipHtml, v.tooltipHtml.contains("<b>x</b>"))
    }

    @Test fun overrideHint() {
        val v = context(snap("a", 42), overridden = true)
        assertTrue(v.tooltipHtml, v.tooltipHtml.contains(ClaudeStatBundle.message("tooltip.override")))
    }
}
