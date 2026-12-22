package io.github.valeriisynenko.claudestat.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class SnapshotParserTest {
    private val now = Instant.ofEpochSecond(1_700_000_000)

    private fun load(name: String): String =
        javaClass.getResourceAsStream("/statusline/$name")!!.bufferedReader(Charsets.UTF_8).use { it.readText() }

    private fun parse(name: String) = SnapshotParser.parse(load(name), now)

    @Test
    fun full() {
        val s = parse("full.json")!!
        assertEquals("516256cc-96b2-437c-ab89-b61e16dd1901", s.sessionId)
        assertEquals("JetBrains-плагін статус-бару Claude", s.sessionName)
        assertEquals("/Users/test/IdeaProjects/claude-stat", s.projectDir)
        assertEquals("/Users/test/IdeaProjects/claude-stat", s.cwd)
        assertEquals("Opus 5.5", s.modelName)
        assertEquals(7, s.contextPercent)
        assertEquals(1_000_000L, s.contextWindowSize)
        assertEquals(73423L, s.contextTokens)
        assertEquals(LimitWindow(7, Instant.ofEpochSecond(1796686800)), s.fiveHour)
        assertEquals(LimitWindow(7, Instant.ofEpochSecond(1797138000)), s.sevenDay)
        assertEquals(now, s.updatedAt)
    }

    @Test
    fun startNull() {
        val s = parse("start-null.json")!!
        assertNull(s.contextPercent)
        assertNull(s.contextTokens)
        assertNull(s.fiveHour)
        assertNull(s.sevenDay)
    }

    @Test
    fun floatRoundsHalfUp() = assertEquals(8, parse("float.json")!!.contextPercent)

    @Test
    fun oneWindow() {
        val s = parse("one-window.json")!!
        assertNull(s.fiveHour)
        assertNotNull(s.sevenDay)
    }

    @Test
    fun broken() = assertNull(parse("broken.json"))

    @Test
    fun missingSessionId() = assertNull(SnapshotParser.parse("""{"cwd":"/x"}""", now))

    @Test
    fun nonObjectAndEmpty() {
        assertNull(SnapshotParser.parse("[1,2]", now))
        assertNull(SnapshotParser.parse("", now))
    }

    @Test
    fun unknownFieldsIgnored() {
        val s = SnapshotParser.parse("""{"session_id":"x","future":{"a":[1,2]},"cwd":"/c"}""", now)!!
        assertEquals("x", s.sessionId)
        assertEquals("/c", s.cwd)
    }

    @Test
    fun stringPercentIsNull() =
        assertNull(SnapshotParser.parse("""{"session_id":"x","context_window":{"used_percentage":"7"}}""", now)!!.contextPercent)

    @Test
    fun objectWhereNumberExpected() {
        val s = SnapshotParser.parse(
            """{"session_id":"x","context_window":{"used_percentage":{"a":1},"context_window_size":{}},"rate_limits":{"five_hour":{"used_percentage":{},"resets_at":[]}}}""",
            now,
        )!!
        assertNull(s.contextPercent)
        assertNull(s.contextWindowSize)
        assertNull(s.fiveHour)
    }

    @Test
    fun outOfRangeResetsAtDropsWindow() {
        val s = SnapshotParser.parse(
            """{"session_id":"x","rate_limits":{"five_hour":{"used_percentage":5,"resets_at":9000000000000000000},"seven_day":{"used_percentage":5,"resets_at":1797138000}}}""",
            now,
        )!!
        assertNull(s.fiveHour)
        assertNotNull(s.sevenDay)
    }

    @Test
    fun roundsDown() =
        assertEquals(7, SnapshotParser.parse("""{"session_id":"x","context_window":{"used_percentage":7.4}}""", now)!!.contextPercent)

    @Test fun parsesSessionCost() {
        val s = SnapshotParser.parse(load("full.json"), java.time.Instant.EPOCH)!!
        org.junit.Assert.assertEquals(7.0139151, s.costUsd!!, 1e-9)
    }

    @Test
    fun transcriptPathParsed() = assertEquals("/tmp/transcript.jsonl", parse("full.json")!!.transcriptPath)

    @Test
    fun transcriptPathMissingIsNull() = assertNull(parse("one-window.json")!!.transcriptPath)

    @Test
    fun subagentsDirFromTranscript() =
        assertEquals(java.nio.file.Path.of("/tmp/transcript/subagents"), parse("full.json")!!.subagentsDir())

    @Test
    fun subagentsDirNullForNonJsonl() =
        assertNull(parse("full.json")!!.copy(transcriptPath = "x.txt").subagentsDir())

    @Test
    fun bridgePidParsed() =
        assertEquals(4242L, SnapshotParser.parse("""{"claude_stat_pid":4242,"session_id":"x"}""", now)!!.pid)

    @Test
    fun bridgePidMissingOrInvalidIsNull() {
        assertNull(parse("full.json")!!.pid)
        assertNull(SnapshotParser.parse("""{"claude_stat_pid":0,"session_id":"x"}""", now)!!.pid)
    }
}
