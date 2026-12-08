package io.github.valeriisynenko.claudestat.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class ColorModelTest {
    private val s = ColorStops(70, 85, 95)

    @Test fun positionAnchors() {
        assertEquals(0.0, colorPosition(50, s), 1e-9)
        assertEquals(0.5, colorPosition(60, s), 1e-9)
        assertEquals(1.0, colorPosition(70, s), 1e-9)
        assertEquals(2.0, colorPosition(85, s), 1e-9)
        assertEquals(2.5, colorPosition(90, s), 1e-9)
        assertEquals(3.0, colorPosition(95, s), 1e-9)
    }

    @Test fun positionBetweenYellowAndOrange() {
        val p = colorPosition(77, s)
        assertTrue(p > 1.0 && p < 2.0)
    }

    @Test fun positionClampsAndNull() {
        assertEquals(3.0, colorPosition(120, s), 1e-9)
        assertEquals(0.0, colorPosition(-5, s), 1e-9)
        assertEquals(0.0, colorPosition(null, s), 1e-9)
    }

    @Test fun degenerateStopsStayFinite() {
        val d = ColorStops(80, 80, 80)
        assertEquals(3.0, colorPosition(80, d), 1e-9)
        val below = colorPosition(79, d)
        assertTrue(below.isFinite() && below in 0.0..1.0)
        for (p in 0..100) assertTrue(colorPosition(p, d).isFinite())
    }

    @Test fun zones() {
        assertEquals(Zone.GREEN, zoneOf(69, s))
        assertEquals(Zone.YELLOW, zoneOf(70, s))
        assertEquals(Zone.ORANGE, zoneOf(85, s))
        assertEquals(Zone.RED, zoneOf(95, s))
        assertEquals(Zone.GREEN, zoneOf(null, s))
    }

    @Test fun staleness() {
        val now = Instant.parse("2026-01-01T12:00:00Z")
        assertFalse(isStale(now.minusSeconds(29 * 60 + 59), now))
        assertTrue(isStale(now.minusSeconds(30 * 60), now))
    }

    @Test fun formatAgeUsesLargestUnit() {
        assertEquals("5m", formatAge(Duration.ofMinutes(5)))
        assertEquals("2h", formatAge(Duration.ofMinutes(125)))
        assertEquals("3d", formatAge(Duration.ofHours(80)))
    }
}
