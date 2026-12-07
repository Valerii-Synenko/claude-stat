package io.github.valeriisynenko.claudestat.logic

import io.github.valeriisynenko.claudestat.data.LimitWindow
import io.github.valeriisynenko.claudestat.data.SessionSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class LimitsResolverTest {
    private val now = Instant.parse("2026-01-02T12:00:00Z")
    private fun snap(id: String, at: Instant, five: LimitWindow? = null, seven: LimitWindow? = null) =
        SessionSnapshot(id, null, null, null, null, null, null, null, five, seven, at)

    @Test fun picksNewestWithWindows() {
        val w1 = LimitWindow(10, now.plusSeconds(100)); val w2 = LimitWindow(20, now.plusSeconds(100))
        val r = LimitsResolver.resolve(listOf(
            snap("old", now.minusSeconds(100), five = w1),
            snap("new", now.minusSeconds(10), five = w2),
            snap("newest-no-windows", now),
        ), now)
        assertEquals(w2, r.fiveHour)
        assertEquals(now.minusSeconds(10), r.updatedAt)
    }

    @Test fun dropsExpiredWindow() {
        val r = LimitsResolver.resolve(listOf(
            snap("a", now, five = LimitWindow(50, now.minusSeconds(1)), seven = LimitWindow(5, now.plusSeconds(60))),
        ), now)
        assertNull(r.fiveHour)
        assertEquals(5, r.sevenDay?.usedPercent)
    }

    @Test fun emptyIsAllNull() = assertEquals(Limits(null, null, null), LimitsResolver.resolve(emptyList(), now))
}
