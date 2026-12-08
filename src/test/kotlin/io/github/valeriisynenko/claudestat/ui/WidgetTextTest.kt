package io.github.valeriisynenko.claudestat.ui

import io.github.valeriisynenko.claudestat.bridge.BridgeStatus
import io.github.valeriisynenko.claudestat.data.LimitWindow
import io.github.valeriisynenko.claudestat.data.SessionSnapshot
import io.github.valeriisynenko.claudestat.logic.ColorStops
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class WidgetTextTest {
    private val now = Instant.parse("2026-01-02T12:00:00Z")
    private val ctx = ColorStops(70, 85, 95)
    private val lim = ColorStops(75, 90, 97)

    private fun snap(
        id: String,
        pct: Int?,
        name: String? = id,
        at: Instant = now.minusSeconds(120),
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

    @Test fun context42IsPlainText() {
        val v = context(snap("a", 42))
        assertEquals("ctx", v.label)
        assertEquals(42, v.percent)
        assertFalse(v.colored)
        assertEquals(0.0, v.colorPosition, 1e-9)
    }

    @Test fun context88IsColoredOrange() {
        val v = context(snap("a", 88))
        assertTrue(v.colored)
        assertTrue(v.colorPosition > 2.0 && v.colorPosition < 3.0)
    }

    @Test fun nullPercent() = assertNull(context(snap("a", null)).percent)

    @Test fun clampsAbove100() = assertEquals(100, context(snap("a", 130)).percent)

    @Test fun headerNamesSession() {
        val tip = context(snap("a", 42, name = "Тест.", tokens = 880_000, window = 1_000_000)).tooltipHtml
        assertTrue(tip, tip.contains("Context Window Usage"))
        assertTrue(tip, tip.contains("Тест."))
        assertTrue(tip, tip.contains("<table"))
        assertTrue(tip, tip.contains("880k / 1M"))
    }

    @Test fun sessionNameIsEscaped() {
        val tip = context(snap("a", 42, name = "<b>&x")).tooltipHtml
        assertTrue(tip, tip.contains("&lt;b&gt;&amp;x"))
        assertFalse(tip, tip.contains("<b>&x"))
    }

    @Test fun otherSessionOverThresholdIsMarked() {
        val other = snap("b", 91, name = "Other")
        val v = context(snap("a", 42), listOf(other), listOf(other))
        assertTrue(v.warnOthers)
        assertTrue(v.tooltipHtml, v.tooltipHtml.contains("⚠"))
        assertTrue(v.tooltipHtml, v.tooltipHtml.contains("91%"))
    }

    @Test fun staleShowsAgeAndExplains() {
        val v = context(snap("a", 42, at = now.minus(Duration.ofHours(2))))
        assertTrue(v.stale)
        assertEquals("2h", v.staleAge)
        assertTrue(v.tooltipHtml, v.tooltipHtml.contains("Last reply 2 h 0 min ago"))
        assertTrue(v.tooltipHtml, v.tooltipHtml.contains("data may be outdated"))
    }

    @Test fun staleSuffixReadsAgo() =
        assertEquals("2h ago", io.github.valeriisynenko.claudestat.ClaudeStatBundle.message("widget.stale.suffix", "2h"))

    @Test fun waitingForFirstReply() {
        val tip = context(snap("a", null)).tooltipHtml
        assertTrue(tip, tip.contains("Waiting for Claude"))
    }

    @Test fun titleAndSessionNameOnSeparateLines() {
        val tip = context(snap("a", 42, name = "Тест.")).tooltipHtml
        assertTrue(tip, tip.contains("Context Window Usage</b><br>"))
        assertTrue(tip, tip.contains("Тест."))
    }

    @Test fun keysDoNotWrap() = assertTrue(context(snap("a", 42)).tooltipHtml.contains("nowrap"))

    @Test fun othersWithoutDataAreHiddenAndUnnamedAreLabelled() {
        val noData = snap("aaaaaaaa", null, name = null)
        val unnamed = snap("bbbbbbbb", 12, name = null, at = now.minus(Duration.ofMinutes(5)))
        val tip = context(snap("a", 42), listOf(noData, unnamed)).tooltipHtml
        assertFalse(tip, tip.contains("aaaaaaaa"))
        assertFalse(tip, tip.contains("bbbbbbbb"))
        assertTrue(tip, tip.contains("Unnamed session · 5 min ago — 12%"))
        assertTrue(tip, tip.contains("<b>Other sessions</b>"))
    }

    @Test fun notConnected() = assertTrue(context(null, bridge = BridgeStatus.NOT_CONNECTED).notConnected)

    @Test fun fiveHourLimit() {
        val w = LimitWindow(94, now.plus(Duration.ofMinutes(72)))
        val v = WidgetText.limit(LimitKind.FIVE_HOUR, w, now.minusSeconds(120), lim, now)
        assertEquals("5h", v.label)
        assertEquals(94, v.percent)
        assertTrue(v.colored)
        assertTrue(v.tooltipHtml, v.tooltipHtml.contains("5-hour limit"))
        assertTrue(v.tooltipHtml, v.tooltipHtml.contains("Resets"))
        assertTrue(v.tooltipHtml, v.tooltipHtml.contains("in 1 h 12 min"))
    }

    @Test fun sevenDayWithoutData() {
        val v = WidgetText.limit(LimitKind.SEVEN_DAY, null, null, lim, now)
        assertEquals("7d", v.label)
        assertNull(v.percent)
        assertTrue(v.tooltipHtml, v.tooltipHtml.contains("7-day limit"))
    }

    @Test fun oneDayIsSingular() {
        assertEquals("1 day", WidgetText.resetsIn(Duration.ofHours(30)))
        assertEquals("4 days", WidgetText.resetsIn(Duration.ofHours(100)))
    }

    @Test fun tokensFormat() {
        assertEquals("880k", WidgetText.tokens(880_000))
        assertEquals("1M", WidgetText.tokens(1_000_000))
    }
}
