package io.github.valeriisynenko.claudestat.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.file.Path

class ClaudePathsTest {
    private val home = Path.of("/home/u")

    @Test
    fun configDirOverride() {
        val p = ClaudePaths(mapOf("CLAUDE_CONFIG_DIR" to "/x/y"), home)
        assertEquals(Path.of("/x/y"), p.claudeDir)
        assertEquals(Path.of("/x/y/settings.json"), p.settingsFile)
        assertEquals(Path.of("/x/y/claude-stat"), p.dataDir)
        assertEquals(Path.of("/x/y/claude-stat/sessions"), p.sessionsDir)
        assertEquals(Path.of("/x/y/claude-stat/bridge/bridge.sh"), p.bridgeScript)
        assertEquals(Path.of("/x/y/claude-stat/original-statusline.json"), p.originalStatusLineFile)
        assertEquals(Path.of("/x/y/claude-stat/original-command.txt"), p.originalCommandFile)
    }

    @Test
    fun defaultsToHome() {
        val p = ClaudePaths(emptyMap(), home)
        assertEquals(Path.of("/home/u/.claude/settings.json"), p.settingsFile)
        assertEquals(Path.of("/home/u/.claude/claude-stat"), p.dataDir)
    }

    @Test
    fun blankOverrideIgnored() {
        val p = ClaudePaths(mapOf("CLAUDE_CONFIG_DIR" to " "), home)
        assertEquals(Path.of("/home/u/.claude"), p.claudeDir)
    }
}
