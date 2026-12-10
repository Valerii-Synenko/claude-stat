package io.github.valeriisynenko.claudestat.data

import io.github.valeriisynenko.claudestat.logic.TokenUsage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.time.Instant

class TranscriptAccumulatorTest {
    @get:Rule val tmp = TemporaryFolder()

    private val haiku = "claude-haiku-5-5"

    private fun assistant(
        id: String,
        ts: String = "2026-12-10T10:00:00Z",
        model: String = haiku,
        input: Int = 2,
        output: Int = 372,
        write5m: Int = 33217,
        tools: List<String> = emptyList(),
        breakdown: Boolean = true,
        blockIds: List<String> = tools.indices.map { "$id-$it" },
    ): String {
        val content = tools.indices.joinToString(",") { """{"type":"tool_use","id":"${blockIds[it]}","name":"${tools[it]}","input":{}}""" }
        val cache = if (breakdown) ""","cache_creation":{"ephemeral_5m_input_tokens":$write5m,"ephemeral_1h_input_tokens":0}""" else ""
        return """{"type":"assistant","timestamp":"$ts","message":{"id":"$id","model":"$model","content":[$content],""" +
            """"usage":{"input_tokens":$input,"output_tokens":$output,"cache_creation_input_tokens":$write5m,"cache_read_input_tokens":0$cache}}}"""
    }

    private fun user(ts: String) = """{"type":"user","timestamp":"$ts","message":{"role":"user","content":"hi"}}"""

    private fun file(vararg lines: String): Path {
        val f = tmp.root.toPath().resolve("agent-a.jsonl")
        Files.writeString(f, lines.joinToString("") { it + "\n" })
        return f
    }

    private fun append(f: Path, text: String) {
        Files.writeString(f, text, StandardOpenOption.APPEND)
    }

    @Test
    fun duplicateMessageIdCountedOnce() {
        val u = TranscriptAccumulator(file(assistant("m1"), assistant("m1"))).read()
        assertEquals(mapOf(haiku to TokenUsage(input = 2, output = 372, cacheWrite5m = 33217)), u.byModel)
    }

    @Test
    fun toolUsesCounted() {
        val f = file(
            assistant("m1", tools = listOf("Read")),
            assistant("m1", tools = listOf("Read")),
            assistant("m2", tools = listOf("Read", "Edit")),
        )
        assertEquals(mapOf("Read" to 2, "Edit" to 1), TranscriptAccumulator(f).read().toolCounts)
    }

    @Test
    fun firstAndLastTimestamp() {
        val u = TranscriptAccumulator(file(user("2026-12-10T10:00:00Z"), assistant("m1", ts = "2026-12-10T10:04:12Z"))).read()
        assertEquals(Instant.parse("2026-12-10T10:00:00Z"), u.firstAt)
        assertEquals(Instant.parse("2026-12-10T10:04:12Z"), u.lastAt)
    }

    @Test
    fun partialLastLineWaits() {
        val f = file(assistant("m1", output = 1))
        val acc = TranscriptAccumulator(f)
        val line = assistant("m2", output = 10)
        append(f, line.substring(0, 40))
        assertEquals(1L, acc.read().byModel[haiku]!!.output)
        append(f, line.substring(40) + "\n" + assistant("m3", output = 100) + "\n")
        assertEquals(111L, acc.read().byModel[haiku]!!.output)
        assertEquals(111L, acc.read().byModel[haiku]!!.output)
    }

    @Test
    fun truncatedFileRereads() {
        val f = file(assistant("m1", output = 1), assistant("m2", output = 10), assistant("m3", output = 100))
        val acc = TranscriptAccumulator(f)
        acc.read()
        Files.writeString(f, assistant("x", output = 7) + "\n")
        assertEquals(7L, acc.read().byModel[haiku]!!.output)
    }

    @Test
    fun missingFileIsEmpty() {
        val u = TranscriptAccumulator(tmp.root.toPath().resolve("nope.jsonl")).read()
        assertEquals(AgentUsage.EMPTY, u)
        assertNull(u.firstAt)
    }

    @Test
    fun malformedLineSkipped() {
        val u = TranscriptAccumulator(file("{not json", "[]", assistant("m1", output = 5))).read()
        assertEquals(5L, u.byModel[haiku]!!.output)
    }

    @Test
    fun cacheCreationWithoutBreakdownIs5m() {
        val u = TranscriptAccumulator(file(assistant("m1", write5m = 900, breakdown = false))).read()
        assertEquals(900L, u.byModel[haiku]!!.cacheWrite5m)
    }

    @Test
    fun toolBlocksAcrossLinesOfOneMessageAllCounted() {
        // One reply written as two lines, each carrying a different tool_use block; a repeated line adds nothing.
        val f = file(
            assistant("m1", tools = listOf("Read"), blockIds = listOf("b1")),
            assistant("m1", tools = listOf("Grep"), blockIds = listOf("b2")),
            assistant("m1", tools = listOf("Grep"), blockIds = listOf("b2")),
        )
        assertEquals(mapOf("Read" to 1, "Grep" to 1), TranscriptAccumulator(f).read().toolCounts)
    }

    @Test
    fun syntheticRepliesIgnored() {
        val f = file(assistant("m1", output = 5), assistant("s1", model = "<synthetic>", input = 0, output = 0, write5m = 0))
        assertEquals(setOf(haiku), TranscriptAccumulator(f).read().byModel.keys)
    }
}
