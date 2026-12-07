package io.github.valeriisynenko.claudestat.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path

class ProjectOverrideDetectorTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun root(): Path = tmp.newFolder("proj").toPath()
    private fun write(p: Path, s: String): Path {
        Files.createDirectories(p.parent); Files.writeString(p, s); return p
    }

    @Test fun noClaudeDir() = assertFalse(ProjectOverrideDetector.overrides(root(), emptyList()))

    @Test fun localSettingsWithStatusLine() {
        val r = root()
        write(r.resolve(".claude/settings.local.json"), """{"statusLine":{"command":"x"}}""")
        assertTrue(ProjectOverrideDetector.overrides(r, emptyList()))
    }

    @Test fun projectSettingsWithStatusLine() {
        val r = root()
        write(r.resolve(".claude/settings.json"), """{"statusLine":{"command":"x"}}""")
        assertTrue(ProjectOverrideDetector.overrides(r, emptyList()))
    }

    @Test fun settingsWithoutStatusLine() {
        val r = root()
        write(r.resolve(".claude/settings.json"), """{"a":1}""")
        assertFalse(ProjectOverrideDetector.overrides(r, emptyList()))
    }

    @Test fun invalidJsonIgnored() {
        val r = root()
        write(r.resolve(".claude/settings.json"), "{not json")
        write(r.resolve(".claude/settings.local.json"), "[1,2]")
        assertFalse(ProjectOverrideDetector.overrides(r, emptyList()))
    }

    @Test fun managedFileWithStatusLine() {
        val m = write(tmp.newFolder("m").toPath().resolve("managed-settings.json"), """{"statusLine":{}}""")
        assertTrue(ProjectOverrideDetector.overrides(root(), listOf(m)))
    }

    @Test fun missingManagedIgnored() {
        assertFalse(ProjectOverrideDetector.overrides(root(), listOf(tmp.root.toPath().resolve("nope.json"))))
    }

    @Test fun managedPaths() {
        assertEquals(listOf(Path.of("/Library/Application Support/ClaudeCode/managed-settings.json")),
            ProjectOverrideDetector.managedSettingsFiles("Mac OS X"))
        assertEquals(listOf(Path.of("/etc/claude-code/managed-settings.json")),
            ProjectOverrideDetector.managedSettingsFiles("Linux"))
        assertEquals(
            listOf(
                Path.of("C:\\Program Files\\ClaudeCode\\managed-settings.json"),
                Path.of("C:\\ProgramData\\ClaudeCode\\managed-settings.json"),
            ),
            ProjectOverrideDetector.managedSettingsFiles("Windows 11"),
        )
    }
}
