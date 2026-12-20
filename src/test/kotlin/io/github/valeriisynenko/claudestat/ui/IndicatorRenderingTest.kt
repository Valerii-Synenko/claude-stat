package io.github.valeriisynenko.claudestat.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IndicatorRenderingTest {
    private fun view(percent: Int?) = IndicatorView("5h", percent, 0.0, false, false, null, false, false, "", "5-hour limit")

    @Test fun barAndPercent() {
        val s = segmentsOf(view(40), BarDisplay(bar = true, percent = true))
        assertTrue(s.any { it is Segment.Bar })
        assertTrue(s.any { it is Segment.Text && it.text == "40%" })
    }

    @Test fun barOnly() {
        val s = segmentsOf(view(40), BarDisplay(bar = true, percent = false))
        assertTrue(s.any { it is Segment.Bar })
        assertTrue(s.none { it is Segment.Text && it.text == "40%" })
    }

    @Test fun percentOnly() {
        val s = segmentsOf(view(40), BarDisplay(bar = false, percent = true))
        assertTrue(s.none { it is Segment.Bar })
        assertTrue(s.any { it is Segment.Text && it.text == "40%" })
    }

    @Test fun noDataShowsDashEitherWay() {
        val s = segmentsOf(view(null), BarDisplay(bar = true, percent = false))
        assertEquals(listOf("5h", "—"), s.filterIsInstance<Segment.Text>().map { it.text })
    }

    @Test fun barCarriesRingStyle() {
        val s = segmentsOf(view(40), BarDisplay(bar = true, percent = true, style = BarStyle.RING))
        assertEquals(listOf(BarStyle.RING), s.filterIsInstance<Segment.Bar>().map { it.style })
    }

    @Test fun barDefaultsToLine() {
        val s = segmentsOf(view(40), BarDisplay())
        assertEquals(listOf(BarStyle.LINE), s.filterIsInstance<Segment.Bar>().map { it.style })
    }

    @Test fun ringWithoutBarShowsOnlyPercent() {
        val s = segmentsOf(view(40), BarDisplay(bar = false, percent = false, style = BarStyle.RING))
        assertTrue(s.none { it is Segment.Bar })
        assertTrue(s.any { it is Segment.Text && it.text == "40%" })
    }
}
