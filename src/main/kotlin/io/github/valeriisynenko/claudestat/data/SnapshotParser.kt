package io.github.valeriisynenko.claudestat.data

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import java.time.Instant
import kotlin.math.floor

object SnapshotParser {
    fun parse(json: String, updatedAt: Instant): SessionSnapshot? {
        return try {
            val root = JsonParser.parseString(json)
            if (!root.isJsonObject) return null
            build(root.asJsonObject, updatedAt)
        } catch (_: JsonParseException) {
            null
        } catch (_: IllegalStateException) {
            null
        } catch (_: NumberFormatException) {
            null
        } catch (_: UnsupportedOperationException) {
            null
        }
    }

    private fun build(o: JsonObject, updatedAt: Instant): SessionSnapshot? {
        val sessionId = o.str("session_id")?.takeIf { it.isNotBlank() } ?: return null
        val workspace = o.obj("workspace")
        val ctx = o.obj("context_window")
        val usage = ctx?.obj("current_usage")
        val limits = o.obj("rate_limits")
        val tokens = usage?.let {
            (it.long("input_tokens") ?: 0L) +
                (it.long("cache_creation_input_tokens") ?: 0L) +
                (it.long("cache_read_input_tokens") ?: 0L)
        }
        val model = o.obj("model")
        return SessionSnapshot(
            sessionId = sessionId,
            sessionName = o.str("session_name"),
            projectDir = workspace?.str("project_dir"),
            cwd = workspace?.str("current_dir") ?: o.str("cwd"),
            modelName = model?.str("display_name") ?: model?.str("id"),
            contextPercent = ctx?.percent("used_percentage"),
            contextWindowSize = ctx?.long("context_window_size"),
            contextTokens = tokens,
            fiveHour = window(limits?.obj("five_hour")),
            sevenDay = window(limits?.obj("seven_day")),
            updatedAt = updatedAt,
            costUsd = o.obj("cost")?.get("total_cost_usd")?.prim()?.takeIf { it.isNumber }?.asDouble
                ?.takeIf { it.isFinite() && it >= 0 },
            transcriptPath = o.str("transcript_path"),
            pid = o.long("claude_stat_pid")?.takeIf { it > 0 },
        )
    }

    private fun window(o: JsonObject?): LimitWindow? {
        o ?: return null
        val pct = o.percent("used_percentage") ?: return null
        val resets = o.long("resets_at") ?: return null
        val at = try {
            Instant.ofEpochSecond(resets)
        } catch (_: java.time.DateTimeException) {
            return null
        }
        return LimitWindow(pct, at)
    }

    private fun JsonElement?.prim() = this?.takeIf { it.isJsonPrimitive }?.asJsonPrimitive

    private fun JsonObject.obj(k: String): JsonObject? = get(k)?.takeIf { it.isJsonObject }?.asJsonObject
    private fun JsonObject.str(k: String): String? = get(k).prim()?.takeIf { it.isString }?.asString
    private fun JsonObject.long(k: String): Long? = get(k).prim()?.takeIf { it.isNumber }?.asBigDecimal?.toLong()
    private fun JsonObject.percent(k: String): Int? =
        get(k).prim()?.takeIf { it.isNumber }?.let { floor(it.asDouble + 0.5).toInt() }
}
