package io.github.valeriisynenko.claudestat.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.FileTime
import java.time.Instant

class SubagentScannerTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun dir(): Path = tmp.root.toPath().resolve("s/subagents").also { Files.createDirectories(it) }

    private fun meta(d: Path, id: String, json: String) = Files.writeString(d.resolve("agent-$id.meta.json"), json)

    private fun reply(id: String, ts: String, output: Int = 1) =
        """{"type":"assistant","timestamp":"$ts","message":{"id":"$id","model":"claude-sonnet-5-5","content":[],""" +
            """"usage":{"input_tokens":0,"output_tokens":$output}}}""" + "\n"

    private fun transcript(d: Path, id: String, vararg lines: String) =
        Files.writeString(d.resolve("agent-$id.jsonl"), lines.joinToString(""))

    @Test
    fun metaAndTranscriptMerged() {
        val d = dir()
        meta(d, "a1", """{"agentType":"general-purpose","isBuiltIn":true,"description":"Implement Task 7","model":"sonnet","requestShape":"background","finished":true}""")
        transcript(d, "a1", reply("m1", "2026-12-10T10:00:00Z", output = 5))
        val a = SubagentScanner(d, emptyList()).scan().single()
        assertEquals("a1", a.id)
        assertEquals("Implement Task 7", a.name)
        assertEquals("general-purpose", a.agentType)
        assertEquals("sonnet", a.metaModel)
        assertTrue(a.background)
        assertTrue(a.finished)
        assertEquals(AgentRights.BuiltIn, a.rights)
        assertEquals(5L, a.usage.byModel["claude-sonnet-5-5"]!!.output)
        assertEquals(Instant.parse("2026-12-10T10:00:00Z"), a.startedAt)
    }

    @Test
    fun metaOnlyAgentListed() {
        val d = dir()
        meta(d, "a1", """{"agentType":"general-purpose","isBuiltIn":true,"description":"Just started"}""")
        val a = SubagentScanner(d, emptyList()).scan().single()
        assertEquals("Just started", a.name)
        assertEquals(AgentUsage.EMPTY, a.usage)
        assertFalse(a.finished)
    }

    @Test
    fun transcriptOnlyAgentListed() {
        val d = dir()
        transcript(d, "a9", reply("m1", "2026-12-10T10:00:00Z"))
        val a = SubagentScanner(d, emptyList()).scan().single()
        assertEquals("a9", a.name)
        assertEquals(AgentRights.Unknown, a.rights)
    }

    @Test
    fun emptyDescriptionFallsBackToType() {
        val d = dir()
        meta(d, "a1", """{"agentType":"Explore","isBuiltIn":true,"description":"  "}""")
        assertEquals("Explore", SubagentScanner(d, emptyList()).scan().single().name)
    }

    @Test
    fun customAgentRightsResolved() {
        val d = dir()
        val agents = tmp.root.toPath().resolve("agents").also { Files.createDirectories(it) }
        Files.writeString(agents.resolve("rev.md"), "---\ntools: Read\n---\n")
        meta(d, "a1", """{"agentType":"rev","isBuiltIn":false,"description":"Review"}""")
        assertEquals(AgentRights.Custom(listOf("Read"), null), SubagentScanner(d, listOf(agents)).scan().single().rights)
    }

    @Test
    fun sortedByStart() {
        val d = dir()
        transcript(d, "b", reply("m1", "2026-12-10T11:00:00Z"))
        transcript(d, "a", reply("m1", "2026-12-10T12:00:00Z"))
        transcript(d, "c", reply("m1", "2026-12-10T10:00:00Z"))
        assertEquals(listOf("c", "b", "a"), SubagentScanner(d, emptyList()).scan().map { it.id })
    }

    @Test
    fun metaOnlyStartsAtFileTime() {
        val d = dir()
        meta(d, "a1", """{"description":"x"}""")
        Files.setLastModifiedTime(d.resolve("agent-a1.meta.json"), FileTime.from(Instant.parse("2026-12-10T09:00:00Z")))
        assertEquals(Instant.parse("2026-12-10T09:00:00Z"), SubagentScanner(d, emptyList()).scan().single().startedAt)
    }

    @Test
    fun missingDirEmpty() = assertEquals(emptyList<SubagentInfo>(), SubagentScanner(tmp.root.toPath().resolve("none"), emptyList()).scan())

    @Test
    fun accumulatorReusedAcrossScans() {
        val d = dir()
        transcript(d, "a1", reply("m1", "2026-12-10T10:00:00Z", output = 1))
        val s = SubagentScanner(d, emptyList())
        assertEquals(1L, s.scan().single().usage.byModel["claude-sonnet-5-5"]!!.output)
        Files.writeString(d.resolve("agent-a1.jsonl"), reply("m2", "2026-12-10T10:01:00Z", output = 10), StandardOpenOption.APPEND)
        assertEquals(11L, s.scan().single().usage.byModel["claude-sonnet-5-5"]!!.output)
    }

    @Test
    fun metaUpdateNoticed() {
        val d = dir()
        meta(d, "a1", """{"description":"x","finished":false}""")
        val s = SubagentScanner(d, emptyList())
        assertFalse(s.scan().single().finished)
        meta(d, "a1", """{"description":"x","finished":true}""")
        Files.setLastModifiedTime(d.resolve("agent-a1.meta.json"), FileTime.from(Instant.now().plusSeconds(5)))
        assertTrue(s.scan().single().finished)
    }
}
