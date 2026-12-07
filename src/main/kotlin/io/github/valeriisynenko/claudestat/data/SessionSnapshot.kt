package io.github.valeriisynenko.claudestat.data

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
)
