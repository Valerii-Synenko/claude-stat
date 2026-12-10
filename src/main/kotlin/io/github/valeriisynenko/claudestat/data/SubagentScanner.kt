package io.github.valeriisynenko.claudestat.data

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.time.Instant

/** One subagent of a session, as shown in the Context Window popup. */
data class SubagentInfo(
    val id: String,
    /** `description`, else `agentType`, else [id]. */
    val name: String,
    val agentType: String?,
    /** `meta.json` model alias (e.g. "sonnet"); only a fallback until the transcript names the model. */
    val metaModel: String?,
    val background: Boolean,
    val finished: Boolean,
    val usage: AgentUsage,
    val rights: AgentRights,
    /** First transcript timestamp, else the earliest file mtime. */
    val startedAt: Instant,
)

/**
 * Reads `<session>/subagents/agent-<id>.meta.json` and `agent-<id>.jsonl`. Keeps one [TranscriptAccumulator] per agent
 * across calls so only appended transcript bytes are parsed; `meta.json` is re-read only when its mtime changes.
 */
class SubagentScanner(private val dir: Path, private val agentDirs: List<Path>) {
    private class Meta(
        val agentType: String?,
        val isBuiltIn: Boolean,
        val description: String?,
        val model: String?,
        val background: Boolean,
        val finished: Boolean,
    )

    private class Cached(val mtime: FileTime, val meta: Meta?, val rights: AgentRights)

    private val accumulators = HashMap<String, TranscriptAccumulator>()
    private val metas = HashMap<String, Cached>()

    /** Sorted by start time, then id. Never throws; a missing directory gives an empty list. */
    fun scan(): List<SubagentInfo> {
        val files = try {
            Files.newDirectoryStream(dir, "agent-*").use { it.toList() }
        } catch (_: Exception) {
            return emptyList()
        }
        val ids = LinkedHashMap<String, MutableList<Path>>()
        for (f in files) {
            val name = f.fileName.toString()
            val id = when {
                name.endsWith(".meta.json") -> name.removeSuffix(".meta.json")
                name.endsWith(".jsonl") -> name.removeSuffix(".jsonl")
                else -> continue
            }.removePrefix("agent-")
            ids.getOrPut(id) { ArrayList() }.add(f)
        }
        accumulators.keys.retainAll(ids.keys)
        metas.keys.retainAll(ids.keys)
        return ids.map { (id, paths) -> info(id, paths) }.sortedWith(compareBy({ it.startedAt }, { it.id }))
    }

    private fun info(id: String, paths: List<Path>): SubagentInfo {
        val transcript = dir.resolve("agent-$id.jsonl")
        val usage = if (Files.exists(transcript)) accumulators.getOrPut(id) { TranscriptAccumulator(transcript) }.read() else AgentUsage.EMPTY
        val cached = meta(id)
        val meta = cached?.meta
        val name = meta?.description?.takeIf { it.isNotBlank() } ?: meta?.agentType?.takeIf { it.isNotBlank() } ?: id
        return SubagentInfo(
            id = id,
            name = name.trim(),
            agentType = meta?.agentType,
            metaModel = meta?.model,
            background = meta?.background ?: false,
            finished = meta?.finished ?: false,
            usage = usage,
            rights = cached?.rights ?: AgentRights.Unknown,
            startedAt = usage.firstAt ?: paths.mapNotNull(::mtime).minOrNull() ?: Instant.EPOCH,
        )
    }

    private fun meta(id: String): Cached? {
        val f = dir.resolve("agent-$id.meta.json")
        val t = try {
            Files.getLastModifiedTime(f)
        } catch (_: Exception) {
            metas.remove(id)
            return null
        }
        metas[id]?.takeIf { it.mtime == t }?.let { return it }
        val meta = try {
            parse(JsonParser.parseString(String(Files.readAllBytes(f), StandardCharsets.UTF_8)).asJsonObject)
        } catch (_: Exception) {
            // Half-written file: keep what we had until the next change.
            return metas[id]
        }
        val rights = AgentRightsResolver.resolve(meta.agentType, meta.isBuiltIn, agentDirs)
        return Cached(t, meta, rights).also { metas[id] = it }
    }

    private fun parse(o: JsonObject) = Meta(
        agentType = o.str("agentType"),
        isBuiltIn = o.bool("isBuiltIn"),
        description = o.str("description"),
        model = o.str("model"),
        background = o.str("requestShape") == "background",
        finished = o.bool("finished"),
    )

    private fun mtime(p: Path): Instant? = try {
        Files.getLastModifiedTime(p).toInstant()
    } catch (_: Exception) {
        null
    }

    private fun JsonObject.str(k: String): String? =
        get(k)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
    private fun JsonObject.bool(k: String): Boolean =
        get(k)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }?.asBoolean ?: false
}
