package io.github.valeriisynenko.claudestat.data

import java.nio.file.Path

class ClaudePaths(
    env: Map<String, String> = System.getenv(),
    home: Path = Path.of(System.getProperty("user.home")),
) {
    val claudeDir: Path = env["CLAUDE_CONFIG_DIR"]?.takeIf { it.isNotBlank() }?.let { Path.of(it) } ?: home.resolve(".claude")
    val settingsFile: Path = claudeDir.resolve("settings.json")
    val dataDir: Path = claudeDir.resolve("claude-stat")
    val sessionsDir: Path = dataDir.resolve("sessions")
    val bridgeDir: Path = dataDir.resolve("bridge")
    val bridgeScript: Path = bridgeDir.resolve("bridge.sh")
    val bridgeScriptPs1: Path = bridgeDir.resolve("bridge.ps1")
    val originalStatusLineFile: Path = dataDir.resolve("original-statusline.json")
    val originalCommandFile: Path = dataDir.resolve("original-command.txt")
}
