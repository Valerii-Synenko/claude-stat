package io.github.valeriisynenko.claudestat.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class SeverityTest {
    private val t = Thresholds(70, 85)

    @Test fun boundaries() {
        assertEquals(Severity.NORMAL, severityOf(69, t))
        assertEquals(Severity.WARNING, severityOf(70, t))
        assertEquals(Severity.WARNING, severityOf(84, t))
        assertEquals(Severity.CRITICAL, severityOf(85, t))
    }

    @Test fun nullIsNormal() = assertEquals(Severity.NORMAL, severityOf(null, t))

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
