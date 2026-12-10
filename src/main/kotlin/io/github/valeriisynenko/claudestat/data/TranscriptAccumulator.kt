package io.github.valeriisynenko.claudestat.data

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import io.github.valeriisynenko.claudestat.logic.TokenUsage
import java.nio.channels.FileChannel
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.FileTime
import java.time.Instant

/** What one subagent transcript adds up to. */
data class AgentUsage(
    /** Model id → usage, counting each `message.id` once. */
    val byModel: Map<String, TokenUsage>,
    /** `tool_use` block name → number of calls. */
    val toolCounts: Map<String, Int>,
    val firstAt: Instant?,
    val lastAt: Instant?,
) {
    companion object {
        val EMPTY = AgentUsage(emptyMap(), emptyMap(), null, null)
    }
}

/**
 * Reads a subagent's JSONL transcript incrementally: only bytes appended since the last [read] are parsed, and a
 * line without its trailing newline waits for the next call. One reply is often written as several lines with the
 * same `message.id`: usage is repeated (the last record wins), while each line may carry different content blocks
 * (tool calls are merged by block id). `<synthetic>` replies (API errors, interruptions) are skipped.
 * Not thread-safe; one instance per file.
 */
class TranscriptAccumulator(private val file: Path) {
    /** [tools]: `tool_use` block id → name, merged across all lines of the reply. */
    private class Reply(val model: String, val usage: TokenUsage, val tools: LinkedHashMap<String, String>)

    private var offset = 0L
    private var size = -1L
    private var mtime: FileTime? = null
    private val replies = LinkedHashMap<String, Reply>()
    private var firstAt: Instant? = null
    private var lastAt: Instant? = null
    private var cached = AgentUsage.EMPTY

    /** Never throws; a missing or unreadable file gives the last known result (empty at first). */
    fun read(): AgentUsage {
        try {
            if (!Files.exists(file)) return cached
            val newSize = Files.size(file)
            val newMtime = Files.getLastModifiedTime(file)
            if (newSize == size && newMtime == mtime) return cached
            if (newSize < offset) reset()
            size = newSize
            mtime = newMtime
            if (newSize > offset) consume(readTail(newSize))
            cached = AgentUsage(byModel(), toolCounts(), firstAt, lastAt)
        } catch (_: Exception) {
        }
        return cached
    }

    private fun reset() {
        offset = 0
        replies.clear()
        firstAt = null
        lastAt = null
    }

    private fun readTail(end: Long): ByteArray {
        FileChannel.open(file, StandardOpenOption.READ).use { ch ->
            val buf = ByteBuffer.allocate((end - offset).toInt())
            ch.position(offset)
            while (buf.hasRemaining() && ch.read(buf) > 0) Unit
            return buf.array().copyOf(buf.position())
        }
    }

    /** Parses complete lines only and advances [offset] past them. */
    private fun consume(bytes: ByteArray) {
        val lastNl = bytes.lastIndexOf('\n'.code.toByte())
        if (lastNl < 0) return
        String(bytes, 0, lastNl, StandardCharsets.UTF_8).split('\n').forEach(::line)
        offset += lastNl + 1
    }

    private fun line(text: String) {
        if (text.isBlank()) return
        val o = try {
            JsonParser.parseString(text).takeIf { it.isJsonObject }?.asJsonObject
        } catch (_: Exception) {
            null
        } ?: return
        o.str("timestamp")?.let { ts ->
            try {
                val t = Instant.parse(ts)
                if (firstAt == null || t < firstAt) firstAt = t
                if (lastAt == null || t > lastAt) lastAt = t
            } catch (_: Exception) {
            }
        }
        if (o.str("type") != "assistant") return
        val msg = o.obj("message") ?: return
        val id = msg.str("id") ?: return
        val model = msg.str("model")?.takeIf { it != SYNTHETIC } ?: return
        val u = msg.obj("usage")
        val breakdown = u?.obj("cache_creation")
        val usage = TokenUsage(
            input = u.long("input_tokens"),
            output = u.long("output_tokens"),
            cacheWrite5m = if (breakdown != null) breakdown.long("ephemeral_5m_input_tokens") else u.long("cache_creation_input_tokens"),
            cacheWrite1h = breakdown.long("ephemeral_1h_input_tokens"),
            cacheRead = u.long("cache_read_input_tokens"),
        )
        val tools = replies[id]?.tools ?: LinkedHashMap()
        msg.get("content")?.takeIf { it.isJsonArray }?.asJsonArray?.forEachIndexed { i, b ->
            val block = b.takeIf { it.isJsonObject }?.asJsonObject?.takeIf { it.str("type") == "tool_use" } ?: return@forEachIndexed
            val name = block.str("name") ?: return@forEachIndexed
            tools[block.str("id") ?: "#$i"] = name
        }
        replies[id] = Reply(model, usage, tools)
    }

    private fun byModel(): Map<String, TokenUsage> {
        val m = LinkedHashMap<String, TokenUsage>()
        for (r in replies.values) m[r.model] = (m[r.model] ?: TokenUsage()) + r.usage
        return m
    }

    private fun toolCounts(): Map<String, Int> {
        val m = LinkedHashMap<String, Int>()
        for (r in replies.values) for (t in r.tools.values) m[t] = (m[t] ?: 0) + 1
        return m
    }

    private companion object {
        const val SYNTHETIC = "<synthetic>"
    }

    private fun JsonObject.obj(k: String): JsonObject? = get(k)?.takeIf { it.isJsonObject }?.asJsonObject
    private fun JsonObject.str(k: String): String? =
        get(k)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
    private fun JsonObject?.long(k: String): Long =
        this?.get(k)?.takeIf(JsonElement::isJsonPrimitive)?.asJsonPrimitive?.takeIf { it.isNumber }?.asLong ?: 0L
}
