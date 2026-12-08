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

    private fun withCost(id: String, cost: Double?) =
        snap(id, 42, name = "S", tokens = 50_000, window = 1_000_000).copy(costUsd = cost)

    private fun context(
        current: SessionSnapshot?,
        others: List<SessionSnapshot> = emptyList(),
        over: List<SessionSnapshot> = emptyList(),
        bridge: BridgeStatus = BridgeStatus.CONNECTED,
        overridden: Boolean = false,
        rows: ContextRows = ContextRows(),
    ) = WidgetText.context(current, others, over, ctx, now, bridge, overridden, rows)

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
        assertTrue(tip, tip.contains("Тест."))
        assertTrue(tip, tip.contains("<table"))
        assertTrue(tip, tip.contains("880k / 1M"))
    }

    @Test fun sessionNameIsEscaped() {
        val tip = context(snap("a", 42, name = "<b>&x")).tooltipHtml
        assertTrue(tip, tip.contains("&lt;b&gt;&amp;x"))
        assertFalse(tip, tip.contains("<b>&x"))
    }

    @Test fun otherSessionOverThresholdSetsWarnFlag() {
        val other = snap("b", 91, name = "Other")
        assertTrue(context(snap("a", 42), listOf(other), listOf(other)).warnOthers)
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

    @Test fun titleIsSeparateAndBodyStartsWithCenteredSessionName() {
        val v = context(snap("a", 42, name = "Тест."))
        assertEquals("Context Window", v.title)
        assertTrue(v.tooltipHtml, v.tooltipHtml.startsWith("<html><center>Тест.</center>"))
    }

    @Test fun noSeparatorsInDetails() {
        val other = snap("b", 91)
        assertFalse(context(snap("a", 42), listOf(other), listOf(other), overridden = true).tooltipHtml.contains("<hr>"))
        val w = LimitWindow(22, now.plus(Duration.ofDays(4)))
        assertFalse(WidgetText.limit(LimitKind.FIVE_HOUR, w, now, lim, now).tooltipHtml.contains("<hr>"))
        assertFalse(WidgetText.limit(LimitKind.FIVE_HOUR, null, null, lim, now).tooltipHtml.contains("<hr>"))
    }

    @Test fun limitTitleIsSeparate() {
        val v = WidgetText.limit(LimitKind.SEVEN_DAY, LimitWindow(22, now.plus(Duration.ofDays(4))), now, lim, now)
        assertEquals("7-day limit", v.title)
        assertTrue(v.tooltipHtml, v.tooltipHtml.startsWith("<html><table"))
    }

    @Test fun keysDoNotWrap() = assertTrue(context(snap("a", 42)).tooltipHtml.contains("nowrap"))

    @Test fun noOtherSessionsList() {
        val other = snap("b", 12, name = "Other")
        val tip = context(snap("a", 42), listOf(other)).tooltipHtml
        assertFalse(tip, tip.contains("Other sessions"))
        assertFalse(tip, tip.contains("12%"))
    }

    @Test fun oneLineWarningWhenAnotherSessionIsHigh() {
        val other = snap("b", 91, name = "Other")
        val tip = context(snap("a", 42), listOf(other), listOf(other)).tooltipHtml
        assertTrue(tip, tip.contains("⚠ Another session in this project is above 70%"))
        assertFalse(tip, tip.contains("91%"))
    }

    @Test fun notConnected() = assertTrue(context(null, bridge = BridgeStatus.NOT_CONNECTED).notConnected)

    @Test fun fiveHourLimit() {
        val w = LimitWindow(94, now.plus(Duration.ofMinutes(72)))
        val v = WidgetText.limit(LimitKind.FIVE_HOUR, w, now.minusSeconds(120), lim, now)
        assertEquals("5h", v.label)
        assertEquals(94, v.percent)
        assertTrue(v.colored)
        assertEquals("5-hour limit", v.title)
        assertTrue(v.tooltipHtml, v.tooltipHtml.contains("Resets"))
        assertTrue(v.tooltipHtml, v.tooltipHtml.contains("in 1 h 12 min"))
    }

    @Test fun sevenDayWithoutData() {
        val v = WidgetText.limit(LimitKind.SEVEN_DAY, null, null, lim, now)
        assertEquals("7d", v.label)
        assertNull(v.percent)
        assertEquals("7-day limit", v.title)
    }

    @Test fun oneDayIsSingular() {
        assertEquals("1 day", WidgetText.resetsIn(Duration.ofHours(30)))
        assertEquals("4 days", WidgetText.resetsIn(Duration.ofHours(100)))
    }

    @Test fun tokensFormat() {
        assertEquals("880k", WidgetText.tokens(880_000))
        assertEquals("1M", WidgetText.tokens(1_000_000))
    }

    @Test fun costRowComesAfterModel() {
        val tip = context(withCost("a", 48.6912)).tooltipHtml
        assertTrue(tip, tip.contains("~\$48.69"))
        assertTrue(tip, tip.indexOf("Model") < tip.indexOf("Cost") && tip.indexOf("Cost") < tip.indexOf("Updated"))
    }

    @Test fun noCostRowWithoutCost() = assertFalse(context(withCost("a", null)).tooltipHtml.contains("Cost"))

    @Test fun optionalRowsCanBeHiddenButSessionAndUpdatedStay() {
        val rows = ContextRows(full = false, tokens = false, model = false, cost = false)
        val tip = context(withCost("a", 1.0), rows = rows).tooltipHtml
        for (hidden in listOf("Full", "Tokens", "Model", "Cost")) assertFalse("$hidden in $tip", tip.contains(hidden))
        assertTrue(tip, tip.contains(">S<"))
        assertTrue(tip, tip.contains("Updated"))
    }

    @Test fun staleNoteStaysEvenWhenRowsHidden() {
        val rows = ContextRows(full = false, tokens = false, model = false, cost = false)
        val tip = context(snap("a", 42, at = now.minus(Duration.ofHours(2))), rows = rows).tooltipHtml
        assertTrue(tip, tip.contains("data may be outdated"))
    }
}
