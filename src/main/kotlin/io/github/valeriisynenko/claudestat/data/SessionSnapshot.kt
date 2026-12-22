package io.github.valeriisynenko.claudestat.data

import java.nio.file.InvalidPathException
import java.nio.file.Path
import java.time.Instant

data class LimitWindow(val usedPercent: Int, val resetsAt: Instant)

data class SessionSnapshot(
    val sessionId: String,
    val sessionName: String?,
    val projectDir: String?,
    val cwd: String?,
    val modelName: String?,
    val contextPercent: Int?,
    val contextWindowSize: Long?,
    val contextTokens: Long?,
    val fiveHour: LimitWindow?,
    val sevenDay: LimitWindow?,
    val updatedAt: Instant,
    /** `cost.total_cost_usd`: the session's cost at API prices (an estimate on Pro/Max plans). */
    val costUsd: Double? = null,
    /** `transcript_path`: the session's JSONL transcript; its subagents live next to it. */
    val transcriptPath: String? = null,
    /** `claude_stat_pid`, added by the bridge: the Claude process that ran the statusLine command. */
    val pid: Long? = null,
) {
    /** `<transcript without .jsonl>/subagents`, or null when the path is missing or not a `.jsonl` file. */
    fun subagentsDir(): Path? {
        val t = transcriptPath?.takeIf { it.isNotBlank() && it.endsWith(".jsonl") } ?: return null
        return try {
            Path.of(t.removeSuffix(".jsonl")).resolve("subagents")
        } catch (_: InvalidPathException) {
            null
        }
    }
}
