package io.github.valeriisynenko.claudestat.bridge

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/**
 * Runs bridge.ps1 under real PowerShell. Skipped when no PowerShell is installed
 * (e.g. macOS dev machines); executed on the Windows CI runner.
 */
class BridgePs1ScriptTest {
    private lateinit var root: Path
    private lateinit var data: Path
    private lateinit var script: Path
    private lateinit var psExe: String

    private class Result(val exit: Int, val out: ByteArray)

    private val isWindows = System.getProperty("os.name").lowercase().contains("win")

    private fun pathDirs(): List<String> =
        (System.getenv("PATH") ?: "").split(File.pathSeparator).filter { it.isNotEmpty() }

    private fun findOnPath(vararg names: String): String? {
        for (dir in pathDirs()) for (n in names) {
            val f = File(dir, n)
            if (f.isFile) return f.absolutePath
        }
        return null
    }

    @Before
    fun setUp() {
        val exe = if (isWindows) findOnPath("powershell.exe") else findOnPath("pwsh")
        assumeTrue("PowerShell not available", exe != null)
        psExe = exe!!
        root = Files.createTempDirectory("bridge ps1 test")
        data = root.resolve("data")
        Files.createDirectories(data.resolve("bridge"))
        script = data.resolve("bridge/bridge.ps1")
        copyScript(script)
    }

    private fun copyScript(target: Path) {
        val res = javaClass.getResourceAsStream("/bridge/bridge.ps1")
        assertTrue("bridge.ps1 resource missing", res != null)
        res!!.use { Files.copy(it, target) }
    }

    private fun original(cmd: String) {
        Files.write(data.resolve("original-command.txt"), cmd.toByteArray(Charsets.UTF_8))
    }

    /** Environment with no Git Bash discoverable, so the PowerShell fallback is used. */
    private fun cleanEnv(pb: ProcessBuilder, extra: Map<String, String> = emptyMap()) {
        val env = pb.environment()
        env.remove("CLAUDE_CODE_GIT_BASH_PATH")
        val fakePf = Files.createDirectories(root.resolve("no-programfiles")).toString()
        env["ProgramFiles"] = fakePf
        env["ProgramW6432"] = fakePf
        env["ProgramFiles(x86)"] = fakePf
        env["PATH"] = pathDirs().filter { !File(it, "git.exe").exists() && !File(it, "git").exists() }
            .joinToString(File.pathSeparator)
        env.putAll(extra)
    }

    private fun run(
        stdin: String,
        scriptPath: Path = script,
        extraEnv: Map<String, String> = emptyMap(),
        stdinBytes: ByteArray = stdin.toByteArray(Charsets.UTF_8),
    ): Result {
        val cmd = mutableListOf(psExe, "-NoProfile")
        if (isWindows) cmd += listOf("-ExecutionPolicy", "Bypass")
        cmd += listOf("-File", scriptPath.toString())
        val pb = ProcessBuilder(cmd).redirectErrorStream(false)
        cleanEnv(pb, extraEnv)
        val p = pb.start()
        p.outputStream.use { it.write(stdinBytes) }
        val out = p.inputStream.readBytes()
        if (!p.waitFor(60, TimeUnit.SECONDS)) {
            p.destroyForcibly()
            throw AssertionError("bridge timed out")
        }
        return Result(p.exitValue(), out)
    }

    private val payload = """{"session_id":"abc-1","session_name":"Привет мир","x":1}"""

    private fun str(r: Result) = String(r.out, Charsets.UTF_8)

    @Test
    fun writesSessionFileWithStdinByteIdentical() {
        val r = run(payload)
        assertEquals(0, r.exit)
        assertArrayEquals(
            payload.toByteArray(Charsets.UTF_8),
            Files.readAllBytes(data.resolve("sessions/abc-1.json")),
        )
        assertFalse(Files.exists(data.resolve("sessions/abc-1.json.tmp")))
    }

    @Test
    fun overwritesExistingSessionFile() {
        run(payload)
        val second = payload.replace("\"x\":1", "\"x\":2")
        assertEquals(0, run(second).exit)
        assertEquals(second, Files.readString(data.resolve("sessions/abc-1.json")))
        assertFalse(Files.exists(data.resolve("sessions/abc-1.json.tmp")))
    }

    @Test
    fun noOriginalMeansEmptyStdout() {
        val r = run(payload)
        assertEquals(0, r.exit)
        assertEquals(0, r.out.size)
    }

    @Test
    fun originalReceivesSameStdin() {
        original("[Text.Encoding]::UTF8.GetByteCount([Console]::In.ReadToEnd())")
        val r = run(payload)
        assertEquals(payload.toByteArray(Charsets.UTF_8).size.toString(), str(r).trim())
    }

    @Test
    fun originalOutputPassesThroughByteIdenticalIncludingCyrillic() {
        original("[Console]::Out.Write([Console]::In.ReadToEnd())")
        val r = run(payload)
        assertArrayEquals(payload.toByteArray(Charsets.UTF_8), r.out)
    }

    @Test
    fun pipesAndQuotesInOriginal() {
        original("""Write-Output "a|b"; [Console]::Out.Write('q"uote')""")
        val r = run(payload)
        assertEquals("a|b\nq\"uote", str(r).replace("\r\n", "\n"))
    }

    @Test
    fun originalFailureStillExitsZero() {
        original("exit 3")
        assertEquals(0, run(payload).exit)
    }

    @Test
    fun unsafeSessionIdWritesNothingButOriginalRuns() {
        original("[Console]::Out.Write('ran')")
        val r = run("""{"session_id":"../evil","a":1}""")
        assertEquals(0, r.exit)
        assertEquals("ran", str(r))
        Files.walk(root).use { s -> assertTrue(s.noneMatch { it.fileName.toString().contains("evil") }) }
        assertFalse(Files.exists(data.resolve("sessions")))
    }

    @Test
    fun unwritableSessionsDirStillRunsOriginal() {
        // A regular file where the sessions directory should be makes every write fail, on any OS.
        Files.writeString(data.resolve("sessions"), "not a directory")
        original("[Console]::Out.Write('ok')")
        val r = run(payload)
        assertEquals(0, r.exit)
        assertEquals("ok", str(r))
        assertTrue(Files.isRegularFile(data.resolve("sessions")))
    }

    @Test
    fun dataDirWithSpaceWorks() {
        val spaced = root.resolve("Data Dir With Space/.claude/claude stat")
        Files.createDirectories(spaced.resolve("bridge"))
        val s = spaced.resolve("bridge/bridge.ps1")
        copyScript(s)
        Files.write(spaced.resolve("original-command.txt"), "[Console]::Out.Write('sp')".toByteArray())
        val r = run(payload, scriptPath = s)
        assertEquals(0, r.exit)
        assertEquals("sp", str(r))
        assertTrue(Files.exists(spaced.resolve("sessions/abc-1.json")))
    }

    @Test
    fun failureToLaunchOriginalExitsZeroAndStillSavesSession() {
        // An existing but non-executable "bash.exe" is accepted as a candidate and fails to start.
        val bogus = Files.createDirectories(root.resolve("bogus/bin")).resolve("bash.exe")
        Files.writeString(bogus, "this is not an executable")
        original("echo hi")
        val r = run(payload, extraEnv = mapOf("CLAUDE_CODE_GIT_BASH_PATH" to bogus.toString()))
        assertEquals(0, r.exit)
        assertEquals(0, r.out.size)
        assertTrue(Files.exists(data.resolve("sessions/abc-1.json")))
    }

    // ---- Git Bash detection (Windows only: fake "bash.exe" files are copies of powershell.exe,
    // which accepts -c as -Command and reports its own path) ----

    private val whoAmI = "[Console]::Out.Write((Get-Process -Id \$PID).Path)"

    private fun fakeBash(dir: Path): Path {
        Files.createDirectories(dir)
        val target = dir.resolve("bash.exe")
        Files.copy(Path.of(psExe), target)
        return target
    }

    @Test
    fun system32BashCandidateIsRejectedAndFallsBackToPowerShell() {
        assumeTrue("Windows only", isWindows)
        val fake = fakeBash(root.resolve("fake/System32"))
        original(whoAmI)
        val r = run(payload, extraEnv = mapOf("CLAUDE_CODE_GIT_BASH_PATH" to fake.toString()))
        assertEquals(0, r.exit)
        assertTrue(str(r).endsWith("powershell.exe", ignoreCase = true))
    }

    @Test
    fun windowsAppsBashCandidateIsRejected() {
        assumeTrue("Windows only", isWindows)
        val fake = fakeBash(root.resolve("fake/WindowsApps"))
        original(whoAmI)
        val r = run(payload, extraEnv = mapOf("CLAUDE_CODE_GIT_BASH_PATH" to fake.toString()))
        assertEquals(0, r.exit)
        assertTrue(str(r).endsWith("powershell.exe", ignoreCase = true))
    }

    @Test
    fun gitBashPathEnvTakesPrecedenceOverGitOnPathAndProgramFiles() {
        assumeTrue("Windows only", isWindows)
        val explicit = fakeBash(root.resolve("explicit/bin"))
        val gitRoot = root.resolve("gitroot")
        fakeBash(gitRoot.resolve("bin"))
        Files.createDirectories(gitRoot.resolve("cmd"))
        Files.createFile(gitRoot.resolve("cmd/git.exe"))
        val pf = root.resolve("pf")
        fakeBash(pf.resolve("Git/bin"))
        original(whoAmI)
        val basePath = pathDirs().filter { !File(it, "git.exe").exists() }
        val r = run(
            payload,
            extraEnv = mapOf(
                "CLAUDE_CODE_GIT_BASH_PATH" to explicit.toString(),
                "PATH" to (listOf(gitRoot.resolve("cmd").toString()) + basePath).joinToString(File.pathSeparator),
                "ProgramFiles" to pf.toString(),
                "ProgramW6432" to pf.toString(),
            ),
        )
        assertEquals(explicit.toString().lowercase(), str(r).lowercase())
    }

    @Test
    fun bashDerivedFromGitExeOnPathBeatsProgramFiles() {
        assumeTrue("Windows only", isWindows)
        val gitRoot = root.resolve("gitroot")
        val derived = fakeBash(gitRoot.resolve("bin"))
        Files.createDirectories(gitRoot.resolve("cmd"))
        Files.createFile(gitRoot.resolve("cmd/git.exe"))
        val pf = root.resolve("pf")
        fakeBash(pf.resolve("Git/bin"))
        original(whoAmI)
        val basePath = pathDirs().filter { !File(it, "git.exe").exists() }
        val r = run(
            payload,
            extraEnv = mapOf(
                "PATH" to (listOf(gitRoot.resolve("cmd").toString()) + basePath).joinToString(File.pathSeparator),
                "ProgramFiles" to pf.toString(),
                "ProgramW6432" to pf.toString(),
            ),
        )
        assertEquals(derived.toString().lowercase(), str(r).lowercase())
    }

    @Test
    fun programFilesGitIsUsedWhenNothingElseFound() {
        assumeTrue("Windows only", isWindows)
        val pf = root.resolve("pf")
        val expected = fakeBash(pf.resolve("Git/bin"))
        original(whoAmI)
        val r = run(payload, extraEnv = mapOf("ProgramFiles" to pf.toString(), "ProgramW6432" to pf.toString()))
        assertEquals(expected.toString().lowercase(), str(r).lowercase())
    }

    @Test
    fun missingDrivePathEntryDoesNotDropOriginal() {
        original("[Console]::Out.Write('still')")
        val badFirst = listOf("Q:\\nonexistent") + pathDirs().filter { !File(it, "git.exe").exists() }
        val r = run(payload, extraEnv = mapOf("PATH" to badFirst.joinToString(File.pathSeparator)))
        assertEquals(0, r.exit)
        assertEquals("still", str(r))
    }

    @Test
    fun bashDerivedFromGitBinGitExe() {
        assumeTrue("Windows only", isWindows)
        val gitRoot = root.resolve("gitroot2")
        val derived = fakeBash(gitRoot.resolve("bin"))
        Files.createFile(gitRoot.resolve("bin/git.exe"))
        original(whoAmI)
        val basePath = pathDirs().filter { !File(it, "git.exe").exists() }
        val r = run(payload, extraEnv = mapOf(
            "PATH" to (listOf(gitRoot.resolve("bin").toString()) + basePath).joinToString(File.pathSeparator)))
        assertEquals(derived.toString().lowercase(), str(r).lowercase())
    }

    @Test
    fun bashDerivedFromMingw64GitExe() {
        assumeTrue("Windows only", isWindows)
        val gitRoot = root.resolve("gitroot3")
        val derived = fakeBash(gitRoot.resolve("bin"))
        Files.createDirectories(gitRoot.resolve("mingw64/bin"))
        Files.createFile(gitRoot.resolve("mingw64/bin/git.exe"))
        original(whoAmI)
        val basePath = pathDirs().filter { !File(it, "git.exe").exists() }
        val r = run(payload, extraEnv = mapOf(
            "PATH" to (listOf(gitRoot.resolve("mingw64/bin").toString()) + basePath).joinToString(File.pathSeparator)))
        assertEquals(derived.toString().lowercase(), str(r).lowercase())
    }

    @Test
    fun gitExeUnderSystem32IsRejected() {
        assumeTrue("Windows only", isWindows)
        val base = root.resolve("fake2")
        fakeBash(base.resolve("bin"))
        Files.createDirectories(base.resolve("System32"))
        Files.createFile(base.resolve("System32/git.exe"))
        original(whoAmI)
        val basePath = pathDirs().filter { !File(it, "git.exe").exists() }
        val r = run(payload, extraEnv = mapOf(
            "PATH" to (listOf(base.resolve("System32").toString()) + basePath).joinToString(File.pathSeparator)))
        assertTrue(str(r).endsWith("powershell.exe", ignoreCase = true))
    }

    @Test
    fun gitExeUnderWindowsAppsIsRejected() {
        assumeTrue("Windows only", isWindows)
        val base = root.resolve("fake3")
        fakeBash(base.resolve("bin"))
        Files.createDirectories(base.resolve("WindowsApps"))
        Files.createFile(base.resolve("WindowsApps/git.exe"))
        original(whoAmI)
        val basePath = pathDirs().filter { !File(it, "git.exe").exists() }
        val r = run(payload, extraEnv = mapOf(
            "PATH" to (listOf(base.resolve("WindowsApps").toString()) + basePath).joinToString(File.pathSeparator)))
        assertTrue(str(r).endsWith("powershell.exe", ignoreCase = true))
    }

    // ---- Step 1b: overhead budget ----

    @Test
    fun overheadVersusNoOpPowerShellIsUnder300ms() {
        assumeTrue("Windows only", isWindows)
        fun time(cmd: List<String>, stdin: ByteArray): Long {
            val pb = ProcessBuilder(cmd)
            cleanEnv(pb)
            val t0 = System.nanoTime()
            val p = pb.start()
            p.outputStream.use { it.write(stdin) }
            p.inputStream.readBytes()
            p.waitFor(60, TimeUnit.SECONDS)
            return (System.nanoTime() - t0) / 1_000_000
        }
        val bridge = listOf(psExe, "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", script.toString())
        val noop = listOf(psExe, "-NoProfile", "-Command", "exit")
        val bytes = payload.toByteArray(Charsets.UTF_8)
        time(bridge, bytes); time(noop, bytes) // warm-up
        val b = (1..10).map { time(bridge, bytes) }.sorted()
        val n = (1..10).map { time(noop, bytes) }.sorted()
        val overhead = b[5] - n[5]
        assertTrue("median bridge overhead ${overhead}ms exceeds 300ms (bridge=$b noop=$n)", overhead < 300)
    }
}
