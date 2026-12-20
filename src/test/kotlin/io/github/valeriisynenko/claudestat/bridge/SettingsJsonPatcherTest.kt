package io.github.valeriisynenko.claudestat.bridge

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Test
import java.nio.file.Path

class SettingsJsonPatcherTest {
    private fun sl(s: String) = JsonParser.parseString(s).asJsonObject

    @Test
    fun keepsUnrelatedKeysAndOrder() {
        val src = """{"a":1,"statusLine":{"type":"command","command":"x"},"z":[1,2],"m":"é<>"}"""
        val out = SettingsJsonPatcher.withStatusLine(src, sl("""{"type":"command","command":"y"}"""))
        assertEquals(listOf("a", "statusLine", "z", "m"), JsonParser.parseString(out).asJsonObject.keySet().toList())
        assertTrue(out.contains("é<>"))
        assertEquals("y", SettingsJsonPatcher.statusLineOf(out)!!.get("command").asString)
    }

    @Test
    fun appendsKeyWhenAbsent() {
        val out = SettingsJsonPatcher.withStatusLine("""{"a":1}""", sl("""{"command":"y"}"""))
        assertEquals(listOf("a", "statusLine"), JsonParser.parseString(out).asJsonObject.keySet().toList())
    }

    @Test
    fun nullRemovesKey() {
        val out = SettingsJsonPatcher.withStatusLine("""{"a":1,"statusLine":{"command":"x"},"b":2}""", null)
        assertEquals(listOf("a", "b"), JsonParser.parseString(out).asJsonObject.keySet().toList())
        assertNull(SettingsJsonPatcher.statusLineOf(out))
    }

    @Test
    fun nullOrBlankInputTreatedAsEmptyObject() {
        assertNull(SettingsJsonPatcher.statusLineOf(null))
        assertNull(SettingsJsonPatcher.statusLineOf("  \n"))
        val out = SettingsJsonPatcher.withStatusLine(null, sl("""{"command":"y"}"""))
        assertEquals("y", SettingsJsonPatcher.statusLineOf(out)!!.get("command").asString)
    }

    @Test(expected = SettingsJsonPatcher.InvalidSettings::class)
    fun brokenJsonThrows() {
        SettingsJsonPatcher.statusLineOf("{broken")
    }

    @Test(expected = SettingsJsonPatcher.InvalidSettings::class)
    fun withStatusLineBrokenJsonThrows() {
        SettingsJsonPatcher.withStatusLine("{broken", null)
    }

    @Test(expected = SettingsJsonPatcher.InvalidSettings::class)
    fun nonObjectRootThrows() {
        SettingsJsonPatcher.statusLineOf("[1,2]")
    }

    @Test
    fun bridgeCommandQuotesPathWithSpace() {
        // On a Windows host toAbsolutePath() turns "/Users/..." into "D:\Users\..."; the POSIX form only runs elsewhere.
        assumeFalse("POSIX host only", CiGate.isWindows)
        assertEquals(
            "sh '/Users/John Doe/.claude/claude-stat/bridge/bridge.sh'",
            bridgeCommand(Path.of("/Users/John Doe/.claude/claude-stat/bridge/bridge.sh"), isWindows = false),
        )
    }

    @Test
    fun bridgeCommandEncodesSingleQuoteAndKeepsDollar() {
        assumeFalse("POSIX host only", CiGate.isWindows)
        assertEquals("sh '/a'\\''b/\$x/bridge.sh'", bridgeCommand(Path.of("/a'b/\$x/bridge.sh"), isWindows = false))
    }

    @Test
    fun bridgeCommandWindowsBackslashPath() {
        assertEquals(
            """powershell -NoProfile -ExecutionPolicy Bypass -File "C:/Users/John Doe/.claude/claude-stat/bridge/bridge.ps1"""",
            bridgeCommand(Path.of("""C:\Users\John Doe\.claude\claude-stat\bridge\bridge.ps1"""), isWindows = true),
        )
    }

    @Test
    fun strictRejectsLooseJson() {
        for (bad in listOf("{a:1}", "{'a':1}", "{\"a\":1 // c\n}", "{\"a\":1} x", "{\"a\":1}{}", """{"a": tru}""")) {
            try {
                SettingsJsonPatcher.statusLineOf(bad)
                throw AssertionError("accepted: $bad")
            } catch (_: SettingsJsonPatcher.InvalidSettings) {
            }
        }
    }

    @Test
    fun bomAccepted() {
        assertNull(SettingsJsonPatcher.statusLineOf("\uFEFF{\"a\":1}"))
    }

    @Test
    fun bridgeCommandWindowsForm() {
        assertEquals(
            """powershell -NoProfile -ExecutionPolicy Bypass -File "C:/Users/John Doe/.claude/claude-stat/bridge/bridge.ps1"""",
            bridgeCommand(Path.of("C:/Users/John Doe/.claude/claude-stat/bridge/bridge.ps1"), isWindows = true),
        )
    }
}
