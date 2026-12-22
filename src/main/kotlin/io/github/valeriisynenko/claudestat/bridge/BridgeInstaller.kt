package io.github.valeriisynenko.claudestat.bridge

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.intellij.openapi.util.SystemInfo
import io.github.valeriisynenko.claudestat.data.ClaudePaths
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions

class BridgeInstaller(
    private val paths: ClaudePaths,
    private val isWindows: Boolean = SystemInfo.isWindows,
) {
    private val script: Path get() = if (isWindows) paths.bridgeScriptPs1 else paths.bridgeScript
    private val ourCommand: String get() = bridgeCommand(script, isWindows)
    private val backupFile: Path get() = paths.settingsFile.resolveSibling("settings.json.claude-stat.bak")

    private fun readSettings(): String? =
        if (Files.exists(paths.settingsFile)) Files.readString(paths.settingsFile) else null

    private fun commandOf(sl: JsonObject?): String? =
        sl?.get("command")?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString

    /** True for any command that runs our bridge script, in whatever form (hand-written, quoted, older format). */
    private fun referencesBridge(cmd: String?): Boolean {
        if (cmd == null) return false
        val c = cmd.replace('\\', '/')
        val dir = paths.bridgeDir.toAbsolutePath().toString().replace('\\', '/')
        return c.contains(dir) || c.contains("claude-stat/bridge/bridge.")
    }

    fun status(): BridgeStatus = synchronized(LOCK) {
        val cmd = commandOf(SettingsJsonPatcher.statusLineOf(readSettings()))
        when {
            cmd == ourCommand -> BridgeStatus.CONNECTED
            Files.exists(paths.originalStatusLineFile) -> BridgeStatus.REPLACED_EXTERNALLY
            else -> BridgeStatus.NOT_CONNECTED
        }
    }

    fun connect(): Unit = synchronized(LOCK) {
        val text = readSettings()
        val current = SettingsJsonPatcher.statusLineOf(text) // throws before any write
        installScripts()
        val currentCommand = commandOf(current)
        when {
            // Ours in some form: never save it as the original (the bridge would then wrap itself).
            currentCommand == ourCommand || referencesBridge(currentCommand) -> Unit
            current != null -> {
                atomicWrite(paths.originalStatusLineFile, current.toString())
                atomicWrite(paths.originalCommandFile, currentCommand ?: "")
            }
            else -> {
                // No statusLine now: any original saved by an earlier connect is stale.
                Files.deleteIfExists(paths.originalStatusLineFile)
                Files.deleteIfExists(paths.originalCommandFile)
            }
        }
        if (text != null && !Files.exists(backupFile)) {
            backup()
        }
        val ours = (current?.deepCopy() ?: JsonObject()).apply {
            addProperty("type", "command")
            addProperty("command", ourCommand)
        }
        atomicWrite(paths.settingsFile, SettingsJsonPatcher.withStatusLine(text, ours))
    }

    private fun backup() {
        Files.copy(paths.settingsFile, backupFile, StandardCopyOption.COPY_ATTRIBUTES)
        try {
            Files.setPosixFilePermissions(backupFile, Files.getPosixFilePermissions(paths.settingsFile))
        } catch (_: UnsupportedOperationException) {
        } catch (_: java.io.IOException) {
        }
    }

    fun disconnect(): Unit = synchronized(LOCK) {
        val text = readSettings()
        if (text != null) {
            val current = SettingsJsonPatcher.statusLineOf(text)
            if (commandOf(current) == ourCommand) {
                val original = readOriginal()
                atomicWrite(paths.settingsFile, SettingsJsonPatcher.withStatusLine(text, original))
            }
            // else: user changed statusLine after connect; leave their choice untouched.
        }
        Files.deleteIfExists(paths.originalStatusLineFile)
        Files.deleteIfExists(paths.originalCommandFile)
    }

    private fun readOriginal(): JsonObject? {
        if (!Files.exists(paths.originalStatusLineFile)) return null
        try {
            val el = JsonParser.parseString(Files.readString(paths.originalStatusLineFile))
            if (el.isJsonObject) return el.asJsonObject
        } catch (_: Exception) {
        }
        val cmd = try {
            if (Files.exists(paths.originalCommandFile)) Files.readString(paths.originalCommandFile) else ""
        } catch (_: Exception) { "" }
        if (cmd.isBlank()) return null
        return JsonObject().apply {
            addProperty("type", "command")
            addProperty("command", cmd)
        }
    }

    /** While connected, rewrites the installed bridge script if this plugin version ships a different one. */
    fun refreshScripts(): Unit = synchronized(LOCK) {
        if (status() != BridgeStatus.CONNECTED) return
        val name = if (isWindows) "bridge.ps1" else "bridge.sh"
        val bundled = javaClass.getResourceAsStream("/bridge/$name")?.use { it.readBytes() } ?: return
        val installed = try { Files.readAllBytes(script) } catch (_: java.io.IOException) { null }
        if (installed == null || !installed.contentEquals(bundled)) installScripts()
    }

    private fun installScripts() {
        val name = if (isWindows) "bridge.ps1" else "bridge.sh"
        val res = javaClass.getResourceAsStream("/bridge/$name")
            ?: error("bridge resource missing: $name")
        Files.createDirectories(paths.bridgeDir)
        res.use { atomicCopy(it.readBytes(), script) }
        try {
            Files.setPosixFilePermissions(script, PosixFilePermissions.fromString("rwxr-xr-x"))
        } catch (_: UnsupportedOperationException) {
        } catch (_: java.io.IOException) {
        }
    }

    private fun atomicWrite(target: Path, content: String) = atomicCopy(content.toByteArray(Charsets.UTF_8), target)

    private fun atomicCopy(bytes: ByteArray, requested: Path) {
        Files.createDirectories(requested.parent)
        // Follow symlinks (dotfile managers) so the link itself is preserved.
        val target = if (Files.isSymbolicLink(requested)) {
            try { requested.toRealPath() } catch (_: java.io.IOException) { requested }
        } else requested
        val tmp = Files.createTempFile(target.parent, target.fileName.toString(), ".tmp")
        try {
            Files.write(tmp, bytes)
            if (Files.exists(target)) {
                try {
                    Files.setPosixFilePermissions(tmp, Files.getPosixFilePermissions(target))
                } catch (_: UnsupportedOperationException) {
                } catch (_: java.io.IOException) {
                }
            }
            try {
                Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(tmp)
        }
    }

    companion object {
        /** JVM-wide: settings page, onboarding balloon, widget click and uninstall may run concurrently. */
        private val LOCK = Any()
    }
}
