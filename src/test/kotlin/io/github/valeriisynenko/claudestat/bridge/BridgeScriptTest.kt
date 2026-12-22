package io.github.valeriisynenko.claudestat.bridge

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.TimeUnit

class BridgeScriptTest {
    private lateinit var root: Path
    private lateinit var data: Path
    private lateinit var script: Path

    private class Result(val exit: Int, val out: ByteArray)

    @Before
    fun setUp() {
        assumeTrue("sh not available", Files.isExecutable(Path.of("/bin/sh")) || Files.isExecutable(Path.of("/usr/bin/sh")))
        root = Files.createTempDirectory("bridge-test")
        data = root.resolve("data")
        Files.createDirectories(data.resolve("bridge"))
        script = data.resolve("bridge/bridge.sh")
        val res = javaClass.getResourceAsStream("/bridge/bridge.sh")
        assertTrue("bridge.sh resource missing", res != null)
        res!!.use { Files.copy(it, script) }
    }

    private fun original(cmd: String) {
        Files.write(data.resolve("original-command.txt"), cmd.toByteArray(Charsets.UTF_8))
    }

    private fun run(stdin: String, env: Map<String, String> = emptyMap()): Result {
        val pb = ProcessBuilder("sh", script.toString()).redirectErrorStream(false)
        pb.environment().remove("CLAUDE_STAT_BRIDGE")
        pb.environment().putAll(env)
        val p = pb.start()
        val reader = java.util.concurrent.CompletableFuture.supplyAsync { p.inputStream.readBytes() }
        try {
            p.outputStream.use { it.write(stdin.toByteArray(Charsets.UTF_8)) }
        } catch (_: java.io.IOException) {
        }
        if (!p.waitFor(10, TimeUnit.SECONDS)) {
            p.descendants().forEach { it.destroyForcibly() }
            p.destroyForcibly()
            throw AssertionError("bridge timed out")
        }
        return Result(p.exitValue(), reader.get(10, TimeUnit.SECONDS))
    }

    private fun shQuote(s: String) = "'" + s.replace("'", "'\\''") + "'"

    private val payload = """{"session_id":"abc-1","session_name":"Привет мир","x":1}"""

    /** The saved snapshot: [payload] with the pid of the bridge's parent (this JVM) prepended. */
    private val saved get() = """{"claude_stat_pid":${ProcessHandle.current().pid()},""" + payload.removePrefix("{")

    @Test
    fun writesSessionFileWithStdin() {
        val r = run(payload)
        assertEquals(0, r.exit)
        assertEquals(saved, Files.readString(data.resolve("sessions/abc-1.json")))
        assertFalse(Files.exists(data.resolve("sessions/abc-1.json.tmp")))
    }

    @Test
    fun inputNotStartingWithBraceIsSavedUnchanged() {
        val spaced = " $payload"
        run(spaced)
        assertEquals(spaced, Files.readString(data.resolve("sessions/abc-1.json")))
    }

    @Test
    fun noOriginalMeansEmptyStdout() {
        val r = run(payload)
        assertEquals(0, r.exit)
        assertEquals(0, r.out.size)
    }

    @Test
    fun originalReceivesSameStdin() {
        original("cat | wc -c | tr -d ' '")
        val r = run(payload)
        assertEquals(payload.toByteArray(Charsets.UTF_8).size.toString(), String(r.out, Charsets.UTF_8).trim())
    }

    @Test
    fun originalOutputPassesThroughByteIdentical() {
        original("cat")
        val r = run(payload)
        assertArrayEquals(payload.toByteArray(Charsets.UTF_8), r.out)
    }

    @Test
    fun pipesAndQuotesInOriginal() {
        original("""echo "a|b" && printf '%s' 'q"uote'""")
        val r = run(payload)
        assertEquals("a|b\nq\"uote", String(r.out, Charsets.UTF_8))
    }

    @Test
    fun originalFailureStillExitsZero() {
        original("exit 3")
        assertEquals(0, run(payload).exit)
    }

    @Test
    fun unsafeSessionIdWritesNothingButOriginalRuns() {
        original("printf ran")
        val r = run("""{"session_id":"../evil","a":1}""")
        assertEquals(0, r.exit)
        assertEquals("ran", String(r.out, Charsets.UTF_8))
        Files.walk(root).use { s -> assertTrue(s.noneMatch { it.fileName.toString().contains("evil") }) }
        assertFalse(Files.exists(data.resolve("sessions")))
    }

    @Test
    fun unwritableSessionsDirStillRunsOriginal() {
        assumeTrue("POSIX only", !System.getProperty("os.name").lowercase().contains("win"))
        assumeTrue("root ignores chmod", System.getProperty("user.name") != "root")
        val sessions = Files.createDirectories(data.resolve("sessions"))
        Files.setPosixFilePermissions(sessions, PosixFilePermissions.fromString("r-x------"))
        try {
            original("printf ok")
            val r = run(payload)
            assertEquals(0, r.exit)
            assertEquals("ok", String(r.out, Charsets.UTF_8))
            assertFalse(Files.exists(sessions.resolve("abc-1.json")))
        } finally {
            Files.setPosixFilePermissions(sessions, PosixFilePermissions.fromString("rwx------"))
        }
    }

    // ---- Recursion guard ----

    @Test
    fun originalThatRunsTheBridgeAgainDoesNotRecurse() {
        // Depth-bounded so that a missing guard fails the assertion instead of fork-looping.
        original("d=\$((\${DEPTH:-0}+1)); export DEPTH=\$d; if [ \$d -lt 5 ]; then sh ${shQuote(script.toString())}; fi; printf 'L%s;' \$d")
        val r = run(payload)
        assertEquals(0, r.exit)
        assertEquals("L1;", String(r.out, Charsets.UTF_8))
    }

    @Test
    fun originalInvokingBridgeTerminatesPromptly() {
        original("sh ${shQuote(script.toString())}")
        val t0 = System.nanoTime()
        val r = run(payload)
        assertEquals(0, r.exit)
        assertEquals(0, r.out.size)
        assertTrue((System.nanoTime() - t0) / 1_000_000 < 5_000)
        assertEquals(saved, Files.readString(data.resolve("sessions/abc-1.json")))
    }

    @Test
    fun nestedInvocationWritesNothingAndRunsNothing() {
        original("printf ran")
        val r = run(payload, env = mapOf("CLAUDE_STAT_BRIDGE" to "1"))
        assertEquals(0, r.exit)
        assertEquals(0, r.out.size)
        assertFalse(Files.exists(data.resolve("sessions")))
    }
}
