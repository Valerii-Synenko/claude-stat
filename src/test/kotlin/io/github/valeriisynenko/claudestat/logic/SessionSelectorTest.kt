package io.github.valeriisynenko.claudestat.logic

import io.github.valeriisynenko.claudestat.data.SessionSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.time.Duration
import java.time.Instant

class SessionSelectorTest {
    @get:Rule val tmp = TemporaryFolder()
    private val now = Instant.parse("2026-01-02T12:00:00Z")
    private val root: Path = Paths.get("/proj/a")

    private fun snap(id: String, dir: String? = "/proj/a", cwd: String? = null, pct: Int? = null, at: Instant = now) =
        SessionSnapshot(id, null, dir, cwd, null, pct, null, null, null, null, at)

    @Test fun belongsTrailingSlash() = assertTrue(SessionSelector.belongsTo(snap("s", dir = "/proj/a/"), root))
    @Test fun belongsSubdirCwd() = assertTrue(SessionSelector.belongsTo(snap("s", dir = null, cwd = "/proj/a/sub"), root))
    @Test fun notBelongsOther() = assertFalse(SessionSelector.belongsTo(snap("s", dir = "/proj/b"), root))
    @Test fun bothNullFalse() = assertFalse(SessionSelector.belongsTo(snap("s", dir = null, cwd = null), root))
    @Test fun invalidPathDoesNotThrow() = assertFalse(SessionSelector.belongsTo(snap("s", dir = "a\u0000b"), root))

    @Test fun belongsSymlinkedRoot() {
        assumeFalse(System.getProperty("os.name").lowercase().contains("win"))
        val real = tmp.newFolder("real").toPath()
        val link = tmp.root.toPath().resolve("link")
        Files.createSymbolicLink(link, real)
        assertTrue(SessionSelector.belongsTo(snap("s", dir = real.toString()), link))
        assertTrue(SessionSelector.belongsTo(snap("s", dir = link.toString()), real))
    }

    @Test fun selectPrefersPreferred() {
        val a = snap("a", at = now); val b = snap("b", at = now.minusSeconds(100))
        assertEquals(b, SessionSelector.select(listOf(a, b), root, "b"))
    }

    @Test fun selectIgnoresPreferredFromOtherProject() {
        val a = snap("a"); val x = snap("x", dir = "/other", at = now.plusSeconds(5))
        assertEquals(a, SessionSelector.select(listOf(a, x), root, "x"))
    }

    @Test fun selectFallsBackToNewest() {
        val a = snap("a", at = now.minusSeconds(10)); val b = snap("b", at = now)
        assertEquals(b, SessionSelector.select(listOf(a, b), root, null))
    }

    @Test fun selectEmptyNull() = assertNull(SessionSelector.select(emptyList(), root, null))

    @Test fun othersOverThreshold() {
        val cur = snap("cur", pct = 90)
        val old = snap("old", pct = 95, at = now.minus(Duration.ofHours(25)))
        val hit = snap("hit", pct = 70)
        val low = snap("low", pct = 69)
        val elsewhere = snap("else", dir = "/other", pct = 99)
        val r = SessionSelector.othersOverThreshold(listOf(cur, old, hit, low, elsewhere), root, cur, 70, now)
        assertEquals(listOf(hit), r)
    }

    @Test fun othersInProjectNewestFirst() {
        val cur = snap("cur"); val a = snap("a", at = now.minusSeconds(50)); val b = snap("b", at = now.minusSeconds(5))
        assertEquals(listOf(b, a), SessionSelector.othersInProject(listOf(cur, a, b), root, cur))
    }
}
