package io.github.valeriisynenko.claudestat.bridge

import com.google.gson.JsonParser
import java.nio.file.Files
import java.nio.file.Path

/** Detects project-level or managed settings that define their own `statusLine`, overriding the user-level bridge. */
object ProjectOverrideDetector {
    fun managedSettingsFiles(osName: String = System.getProperty("os.name")): List<Path> {
        val os = osName.lowercase()
        return listOf(
            when {
                os.contains("mac") || os.contains("darwin") ->
                    Path.of("/Library/Application Support/ClaudeCode/managed-settings.json")
                os.contains("win") -> Path.of("C:\\ProgramData\\ClaudeCode\\managed-settings.json")
                else -> Path.of("/etc/claude-code/managed-settings.json")
            },
        )
    }

    fun overrides(projectRoot: Path, managed: List<Path> = managedSettingsFiles()): Boolean {
        val files = listOf(
            projectRoot.resolve(".claude").resolve("settings.json"),
            projectRoot.resolve(".claude").resolve("settings.local.json"),
        ) + managed
        return files.any(::hasStatusLine)
    }

    private fun hasStatusLine(file: Path): Boolean = try {
        if (!Files.isRegularFile(file)) false
        else {
            val el = JsonParser.parseString(Files.readString(file))
            el.isJsonObject && el.asJsonObject.has("statusLine")
        }
    } catch (_: Exception) {
        false
    }
}
