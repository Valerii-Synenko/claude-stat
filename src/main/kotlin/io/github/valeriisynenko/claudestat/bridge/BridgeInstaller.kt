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

    fun status(): BridgeStatus {
        val cmd = commandOf(SettingsJsonPatcher.statusLineOf(readSettings()))
        return when {
            cmd == ourCommand -> BridgeStatus.CONNECTED
            Files.exists(paths.originalStatusLineFile) -> BridgeStatus.REPLACED_EXTERNALLY
            else -> BridgeStatus.NOT_CONNECTED
        }
    }

    fun connect() {
        val text = readSettings()
        val current = SettingsJsonPatcher.statusLineOf(text) // throws before any write
        installScripts()
        val isOurs = commandOf(current) == ourCommand
        if (!isOurs) {
            if (current != null) {
                atomicWrite(paths.originalStatusLineFile, current.toString())
                atomicWrite(paths.originalCommandFile, commandOf(current) ?: "")
            }
        }
        if (text != null && !Files.exists(backupFile)) {
            Files.copy(paths.settingsFile, backupFile)
        }
        val ours = (current?.deepCopy() ?: JsonObject()).apply {
            addProperty("type", "command")
            addProperty("command", ourCommand)
        }
        atomicWrite(paths.settingsFile, SettingsJsonPatcher.withStatusLine(text, ours))
    }

    fun disconnect() {
        val text = readSettings()
        if (text != null) {
            val current = SettingsJsonPatcher.statusLineOf(text)
            if (commandOf(current) == ourCommand) {
                val original: JsonObject? = if (Files.exists(paths.originalStatusLineFile)) {
                    JsonParser.parseString(Files.readString(paths.originalStatusLineFile)).asJsonObject
                } else null
                atomicWrite(paths.settingsFile, SettingsJsonPatcher.withStatusLine(text, original))
            }
            // else: user changed statusLine after connect; leave their choice untouched.
        }
        Files.deleteIfExists(paths.originalStatusLineFile)
        Files.deleteIfExists(paths.originalCommandFile)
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

    private fun atomicCopy(bytes: ByteArray, target: Path) {
        Files.createDirectories(target.parent)
        val tmp = target.resolveSibling(target.fileName.toString() + ".tmp")
        Files.write(tmp, bytes)
        try {
            Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING)
        }
    }
}
