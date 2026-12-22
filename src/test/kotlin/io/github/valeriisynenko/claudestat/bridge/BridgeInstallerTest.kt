package io.github.valeriisynenko.claudestat.bridge

import com.google.gson.JsonParser
import io.github.valeriisynenko.claudestat.data.ClaudePaths
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

class BridgeInstallerTest {
    private lateinit var home: Path
    private lateinit var paths: ClaudePaths
    private lateinit var installer: BridgeInstaller
    private val orig = """{"statusLine":{"type":"command","command":"ccstatusline","padding":0},"model":"opus"}"""

    private val hostWindows = System.getProperty("os.name").lowercase().contains("win")

    @Before
    fun setUp() {
        home = Files.createTempDirectory("installer test ")
        paths = ClaudePaths(emptyMap(), home)
        installer = BridgeInstaller(paths, isWindows = false)
    }

    private fun writeSettings(s: String) {
        Files.createDirectories(paths.claudeDir)
        Files.writeString(paths.settingsFile, s)
    }

    private fun json(s: String) = JsonParser.parseString(s)
    private fun settings() = json(Files.readString(paths.settingsFile)).asJsonObject
    private val ourCmd get() = bridgeCommand(paths.bridgeScript, isWindows = false)

    @Test
    fun connectWithNoSettingsCreatesFile() {
        installer.connect()
        val sl = settings().getAsJsonObject("statusLine")
        assertEquals(ourCmd, sl.get("command").asString)
        assertEquals("command", sl.get("type").asString)
        assertFalse(Files.exists(paths.originalStatusLineFile))
        assertFalse(Files.exists(paths.originalCommandFile))
        assertFalse(Files.exists(paths.settingsFile.resolveSibling("settings.json.claude-stat.bak")))
        assertTrue(Files.exists(paths.bridgeScript))
        assertEquals(BridgeStatus.CONNECTED, installer.status())
    }

    @Test
    fun connectPreservesOriginal() {
        writeSettings(orig)
        installer.connect()
        val bak = paths.settingsFile.resolveSibling("settings.json.claude-stat.bak")
        assertEquals(orig, Files.readString(bak))
        assertEquals("ccstatusline", Files.readString(paths.originalCommandFile))
        val s = settings()
        val sl = s.getAsJsonObject("statusLine")
        assertEquals(ourCmd, sl.get("command").asString)
        assertEquals(0, sl.get("padding").asInt)
        assertEquals("opus", s.get("model").asString)
        assertEquals(json("""{"type":"command","command":"ccstatusline","padding":0}"""), json(Files.readString(paths.originalStatusLineFile)))
        assertFalse(Files.exists(paths.settingsFile.resolveSibling("settings.json.tmp")))
    }

    @Test
    fun connectTwiceKeepsOriginalAndBackup() {
        writeSettings(orig)
        installer.connect()
        installer.connect()
        assertEquals("ccstatusline", Files.readString(paths.originalCommandFile))
        assertEquals(orig, Files.readString(paths.settingsFile.resolveSibling("settings.json.claude-stat.bak")))
        assertEquals(BridgeStatus.CONNECTED, installer.status())
    }

    @Test
    fun disconnectRestoresOriginal() {
        writeSettings(orig)
        installer.connect()
        installer.disconnect()
        assertEquals(json(orig), json(Files.readString(paths.settingsFile)))
        assertFalse(Files.exists(paths.originalStatusLineFile))
        assertFalse(Files.exists(paths.originalCommandFile))
        assertEquals(BridgeStatus.NOT_CONNECTED, installer.status())
    }

    @Test
    fun disconnectRemovesKeyWhenNoOriginal() {
        writeSettings("""{"model":"opus"}""")
        installer.connect()
        installer.disconnect()
        assertEquals(json("""{"model":"opus"}"""), json(Files.readString(paths.settingsFile)))
    }

    @Test
    fun disconnectWithoutSettingsIsNoop() {
        installer.disconnect()
        assertFalse(Files.exists(paths.settingsFile))
    }

    @Test
    fun statusTransitions() {
        assertEquals(BridgeStatus.NOT_CONNECTED, installer.status())
        writeSettings(orig)
        assertEquals(BridgeStatus.NOT_CONNECTED, installer.status())
        installer.connect()
        assertEquals(BridgeStatus.CONNECTED, installer.status())
        writeSettings("""{"statusLine":{"type":"command","command":"other"}}""")
        assertEquals(BridgeStatus.REPLACED_EXTERNALLY, installer.status())
    }

    @Test
    fun disconnectAfterExternalReplaceLeavesUsersChoice() {
        writeSettings(orig)
        installer.connect()
        val other = """{"statusLine":{"type":"command","command":"other"}}"""
        writeSettings(other)
        installer.disconnect()
        assertEquals(json(other), json(Files.readString(paths.settingsFile)))
        assertFalse(Files.exists(paths.originalStatusLineFile))
    }

    @Test
    fun invalidSettingsThrowsAndLeavesFileUnchanged() {
        writeSettings("{broken")
        try {
            installer.connect()
            throw AssertionError("expected InvalidSettings")
        } catch (e: SettingsJsonPatcher.InvalidSettings) {
        }
        assertEquals("{broken", Files.readString(paths.settingsFile))
        assertFalse(Files.exists(paths.originalStatusLineFile))
        assertFalse(Files.exists(paths.settingsFile.resolveSibling("settings.json.claude-stat.bak")))
    }

    @Test
    fun statusLineWithoutStringCommandStoresObjectAndEmptyCommand() {
        writeSettings("""{"statusLine":{"type":"static","text":"hi"}}""")
        installer.connect()
        assertEquals("", Files.readString(paths.originalCommandFile))
        installer.disconnect()
        assertEquals(json("""{"statusLine":{"type":"static","text":"hi"}}"""), json(Files.readString(paths.settingsFile)))
    }

    @Test
    fun endToEndThroughShWithSpaceInHome() {
        assumeTrue("sh not available", Files.isExecutable(Path.of("/bin/sh")))
        assumeTrue("POSIX only", !hostWindows)
        home = Files.createTempDirectory("installer \$HOME `x` ")
        paths = ClaudePaths(emptyMap(), home)
        installer = BridgeInstaller(paths, isWindows = false)
        writeSettings(orig)
        installer.connect()
        val cmd = settings().getAsJsonObject("statusLine").get("command").asString
        val p = ProcessBuilder("sh", "-c", cmd).start()
        p.outputStream.use { it.write("""{"session_id":"e2e-1","x":1}""".toByteArray()) }
        p.inputStream.readBytes()
        assertTrue(p.waitFor(20, TimeUnit.SECONDS))
        // The bridge's parent is the process that ran the command (Claude; here this JVM) when `sh -c` execs it
        // (bash), or the `sh` itself when it forks (dash); the IDE walks up the ancestors either way.
        val saved = Files.readString(paths.sessionsDir.resolve("e2e-1.json"))
        val pid = Regex("""^\{"claude_stat_pid":(\d+),""").find(saved)?.groupValues?.get(1)?.toLong()
        assertTrue("pid $pid", pid == ProcessHandle.current().pid() || pid == p.pid())
        assertEquals("""{"claude_stat_pid":$pid,"session_id":"e2e-1","x":1}""", saved)
    }

    @Test
    fun refreshScriptsRewritesOutdatedScriptWhileConnected() {
        installer.connect()
        Files.writeString(paths.bridgeScript, "#!/bin/sh\n# old\n")
        installer.refreshScripts()
        val bundled = javaClass.getResourceAsStream("/bridge/bridge.sh")!!.use { it.readBytes() }
        assertTrue(bundled.contentEquals(Files.readAllBytes(paths.bridgeScript)))
    }

    @Test
    fun refreshScriptsDoesNothingWhenNotConnected() {
        installer.refreshScripts()
        assertFalse(Files.exists(paths.bridgeScript))
    }

    @Test
    fun invalidLooseSettingsUntouched() {
        for (bad in listOf("{a:1}", "{'b':1}", "{\"a\":1 // c\n}", "{\"a\":1} junk")) {
            writeSettings(bad)
            try {
                installer.connect()
                throw AssertionError("accepted $bad")
            } catch (_: SettingsJsonPatcher.InvalidSettings) {
            }
            assertEquals(bad, Files.readString(paths.settingsFile))
        }
    }

    @Test
    fun symlinkedSettingsStaysSymlinkAndKeepsMode() {
        assumeTrue("POSIX only", !hostWindows)
        val real = Files.createTempDirectory("dotfiles").resolve("settings.json")
        Files.writeString(real, orig)
        Files.setPosixFilePermissions(real, java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"))
        Files.createDirectories(paths.claudeDir)
        Files.createSymbolicLink(paths.settingsFile, real)
        installer.connect()
        assertTrue(Files.isSymbolicLink(paths.settingsFile))
        assertEquals(ourCmd, json(Files.readString(real)).asJsonObject.getAsJsonObject("statusLine").get("command").asString)
        assertEquals("rw-------", java.nio.file.attribute.PosixFilePermissions.toString(Files.getPosixFilePermissions(real)))
        installer.disconnect()
        assertTrue(Files.isSymbolicLink(paths.settingsFile))
        assertEquals(json(orig), json(Files.readString(real)))
    }

    @Test
    fun disconnectWithCorruptOriginalFallsBackToCommandFile() {
        writeSettings(orig)
        installer.connect()
        Files.writeString(paths.originalStatusLineFile, "{corrupt")
        installer.disconnect()
        val sl = settings().getAsJsonObject("statusLine")
        assertEquals("ccstatusline", sl.get("command").asString)
        assertFalse(Files.exists(paths.originalStatusLineFile))
        assertFalse(Files.exists(paths.originalCommandFile))
    }

    @Test
    fun disconnectWithEmptyOriginalAndNoCommandRemovesKey() {
        writeSettings(orig)
        installer.connect()
        Files.writeString(paths.originalStatusLineFile, "")
        Files.writeString(paths.originalCommandFile, "")
        installer.disconnect()
        assertFalse(settings().has("statusLine"))
        assertFalse(Files.exists(paths.originalStatusLineFile))
    }

    // ---- Self-wrap protection ----

    private fun assertNoOriginalSaved() {
        assertFalse(Files.exists(paths.originalStatusLineFile))
        assertFalse(Files.exists(paths.originalCommandFile))
    }

    @Test
    fun connectOverHandWrittenTildeBridgeCommandSavesNoOriginal() {
        writeSettings("""{"statusLine":{"type":"command","command":"sh ~/.claude/claude-stat/bridge/bridge.sh"}}""")
        installer.connect()
        assertNoOriginalSaved()
        assertEquals(ourCmd, settings().getAsJsonObject("statusLine").get("command").asString)
        assertEquals(BridgeStatus.CONNECTED, installer.status())
    }

    @Test
    fun connectOverDoubleQuotedAbsoluteBridgeCommandSavesNoOriginal() {
        val cmd = "sh \"" + paths.bridgeScript.toAbsolutePath().toString() + "\""
        writeSettings("""{"statusLine":{"type":"command","command":${com.google.gson.JsonPrimitive(cmd)}}}""")
        installer.connect()
        assertNoOriginalSaved()
        assertEquals(ourCmd, settings().getAsJsonObject("statusLine").get("command").asString)
    }

    @Test
    fun connectOverWindowsStyleBridgeCommandSavesNoOriginal() {
        writeSettings("""{"statusLine":{"type":"command","command":"powershell -File \"C:\\Users\\me\\.claude\\claude-stat\\bridge\\bridge.ps1\""}}""")
        installer.connect()
        assertNoOriginalSaved()
    }

    @Test
    fun connectOverForeignBridgeFormKeepsEarlierRealOriginal() {
        writeSettings(orig)
        installer.connect()
        writeSettings("""{"statusLine":{"type":"command","command":"bash ~/.claude/claude-stat/bridge/bridge.sh"}}""")
        assertEquals(BridgeStatus.REPLACED_EXTERNALLY, installer.status())
        installer.connect()
        assertEquals("ccstatusline", Files.readString(paths.originalCommandFile))
        installer.disconnect()
        assertEquals("ccstatusline", settings().getAsJsonObject("statusLine").get("command").asString)
    }

    // ---- Stale original ----

    @Test
    fun reconnectAfterUserRemovedStatusLineDropsStaleOriginal() {
        writeSettings(orig)
        installer.connect()
        writeSettings("""{"model":"opus"}""")
        installer.connect()
        assertNoOriginalSaved()
        installer.disconnect()
        assertFalse(settings().has("statusLine"))
        assertEquals("opus", settings().get("model").asString)
    }

    // ---- Backup permissions ----

    @Test
    fun backupKeepsSourcePermissions() {
        assumeTrue("POSIX only", !hostWindows)
        writeSettings(orig)
        Files.setPosixFilePermissions(paths.settingsFile, java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"))
        installer.connect()
        val bak = paths.settingsFile.resolveSibling("settings.json.claude-stat.bak")
        assertEquals("rw-------", java.nio.file.attribute.PosixFilePermissions.toString(Files.getPosixFilePermissions(bak)))
    }

    // ---- Concurrency ----

    @Test
    fun concurrentConnectDisconnectStaysConsistent() {
        writeSettings(orig)
        val n = 60
        val errors = java.util.concurrent.ConcurrentLinkedQueue<Throwable>()
        val start = java.util.concurrent.CountDownLatch(1)
        fun worker(op: (BridgeInstaller) -> Unit) = Thread {
            start.await()
            repeat(n) {
                try { op(BridgeInstaller(paths, isWindows = false)) } catch (t: Throwable) { errors += t }
            }
        }
        val threads = listOf(
            worker { it.connect() }, worker { it.disconnect() },
            worker { it.connect() }, worker { it.status() },
        )
        threads.forEach { it.start() }
        start.countDown()
        threads.forEach { it.join(60_000) }
        assertTrue("errors: ${errors.map { it.toString() }}", errors.isEmpty())
        settings() // parseable
        installer.disconnect()
        assertEquals(json(orig), json(Files.readString(paths.settingsFile)))
        assertNoOriginalSaved()
    }

    /**
     * Runs the saved statusLine command the way a shell would: from a script file. Passing the command as one
     * ProcessBuilder argument does not work on Windows, where Java does not escape the quotes inside it.
     */
    private fun runWindowsE2e(exe: List<String>, scriptName: String) {
        val inst = BridgeInstaller(paths, isWindows = true)
        inst.connect()
        val cmd = settings().getAsJsonObject("statusLine").get("command").asString
        val script = Files.writeString(home.resolve(scriptName), cmd + "\n")
        val p = ProcessBuilder(exe + script.toString()).redirectErrorStream(true).start()
        p.outputStream.use { it.write("""{"session_id":"win-1","x":1}""".toByteArray()) }
        val output = String(p.inputStream.readBytes())
        assertTrue("bridge did not finish in 60 s", p.waitFor(60, TimeUnit.SECONDS))
        val dir = paths.sessionsDir
        val listing = if (Files.isDirectory(dir)) Files.list(dir).use { s -> s.map { it.fileName.toString() }.toList() } else "missing"
        assertTrue(
            "no session file; command=$cmd; exit=${p.exitValue()}; output=$output; sessionsDir=$dir: $listing",
            Files.exists(dir.resolve("win-1.json")),
        )
    }

    @Test
    fun windowsEndToEndViaGitBash() {
        assumeTrue("Windows only", hostWindows)
        runWindowsE2e(listOf(CiGate.require("Git Bash", CiGate.gitBash())), "statusline.sh")
    }

    @Test
    fun windowsEndToEndViaPowerShell() {
        assumeTrue("Windows only", hostWindows)
        runWindowsE2e(
            listOf(CiGate.require("PowerShell", CiGate.powerShell()), "-NoProfile", "-ExecutionPolicy", "Bypass", "-File"),
            "statusline.ps1",
        )
    }
}
