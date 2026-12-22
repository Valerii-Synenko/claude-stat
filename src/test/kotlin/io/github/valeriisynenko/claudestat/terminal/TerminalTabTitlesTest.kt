package io.github.valeriisynenko.claudestat.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TerminalTabTitlesTest {
    // claude 300 → zsh 200 (tab shell) → IDE 100
    private val parents = mapOf(300L to 200L, 200L to 100L)
    private fun parentOf(pid: Long) = parents[pid]

    @Test
    fun ancestorShellGivesTitle() =
        assertEquals("Session Review", TerminalTabTitles.titleFor(300, mapOf(200L to "Session Review"), ::parentOf))

    @Test
    fun ownPidMatches() =
        assertEquals("Tab", TerminalTabTitles.titleFor(200, mapOf(200L to "Tab"), ::parentOf))

    @Test
    fun unrelatedTabGivesNull() =
        assertNull(TerminalTabTitles.titleFor(300, mapOf(999L to "Other"), ::parentOf))

    @Test
    fun noTitlesGivesNull() = assertNull(TerminalTabTitles.titleFor(300, emptyMap(), ::parentOf))

    @Test
    fun cyclicParentsStop() =
        assertNull(TerminalTabTitles.titleFor(1, mapOf(999L to "X")) { it })
}
