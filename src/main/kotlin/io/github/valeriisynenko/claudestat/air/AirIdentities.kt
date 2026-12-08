package io.github.valeriisynenko.claudestat.air

import com.google.gson.JsonParser
import com.intellij.openapi.application.PathManager
import com.intellij.openapi.diagnostic.logger
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicBoolean

/** Maps an Air `local:<uuid>` session id to the Claude session id via Air's identity registry files. */
object AirIdentities {
    private val warned = AtomicBoolean(false)

    fun lookup(localSessionId: String, configDir: Path = PathManager.getConfigDir()): String? {
        try {
            val root = configDir.resolve("air").resolve("session-identities")
            if (!Files.isDirectory(root)) return null
            Files.newDirectoryStream(root).use { dirs ->
                for (dir in dirs) {
                    val file = dir.resolve("session-identities.json")
                    val found = try {
                        if (Files.isRegularFile(file)) fromFile(file, localSessionId) else null
                    } catch (e: Exception) {
                        if (warned.compareAndSet(false, true)) logger<AirIdentities>().debug("Unreadable $file", e)
                        null
                    }
                    if (found != null) return found
                }
            }
        } catch (e: Exception) {
            if (warned.compareAndSet(false, true)) logger<AirIdentities>().debug("Air identities lookup failed", e)
        }
        return null
    }

    /**
     * Claude session ids of sessions Air itself launched (`launchedByAir: true`). Air also registers sessions it merely
     * observed, such as ones started in the IDE terminal; those are excluded. Empty when Air is absent or unreadable.
     */
    fun allSessionIds(configDir: Path = PathManager.getConfigDir()): Set<String> {
        val out = HashSet<String>()
        try {
            val root = configDir.resolve("air").resolve("session-identities")
            if (!Files.isDirectory(root)) return out
            Files.newDirectoryStream(root).use { dirs ->
                for (dir in dirs) {
                    try {
                        val file = dir.resolve("session-identities.json")
                        if (!Files.isRegularFile(file)) continue
                        val regs = JsonParser.parseString(Files.readString(file)).asJsonObject.getAsJsonArray("registrations") ?: continue
                        for (r in regs) {
                            val o = r.asJsonObject
                            if (o.get("launchedByAir")?.takeIf { it.isJsonPrimitive }?.asBoolean != true) continue
                            o.getAsJsonObject("currentAgentIdentity")?.get("sessionId")?.asString
                                ?.takeIf { it.isNotEmpty() }?.let(out::add)
                        }
                    } catch (e: Exception) {
                        if (warned.compareAndSet(false, true)) logger<AirIdentities>().debug("Unreadable $dir", e)
                    }
                }
            }
        } catch (e: Exception) {
            if (warned.compareAndSet(false, true)) logger<AirIdentities>().debug("Air identities scan failed", e)
        }
        return out
    }

    private fun fromFile(file: Path, localSessionId: String): String? {
        val regs = JsonParser.parseString(Files.readString(file)).asJsonObject.getAsJsonArray("registrations") ?: return null
        for (r in regs) {
            val o = r.asJsonObject
            if (o.get("localSessionId")?.asString != localSessionId) continue
            val sid = o.getAsJsonObject("currentAgentIdentity")?.get("sessionId")?.asString
            if (!sid.isNullOrEmpty()) return sid
        }
        return null
    }
}
