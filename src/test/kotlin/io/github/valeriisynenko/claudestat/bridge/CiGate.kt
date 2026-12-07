package io.github.valeriisynenko.claudestat.bridge

import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/**
 * Gating for tests that need a Windows tool (PowerShell, Git Bash). Locally they are skipped when the tool
 * is missing; on Windows CI (`CI=true`) a missing tool fails the test, so the tests can never silently skip there.
 */
object CiGate {
    val isWindows: Boolean = System.getProperty("os.name").lowercase().contains("win")

    private val strict: Boolean get() = isWindows && System.getenv("CI").equals("true", ignoreCase = true)

    fun <T : Any> require(tool: String, found: T?): T {
        if (found == null && strict) fail("$tool not found on the Windows CI runner")
        assumeTrue("$tool not available", found != null)
        return found!!
    }

    fun pathDirs(): List<String> =
        (System.getenv("PATH") ?: "").split(File.pathSeparator).filter { it.isNotEmpty() }

    fun findOnPath(vararg names: String): String? {
        for (dir in pathDirs()) for (n in names) {
            val f = File(dir, n)
            if (f.isFile) return f.absolutePath
        }
        return null
    }

    /** Windows PowerShell on Windows, `pwsh` elsewhere. */
    fun powerShell(): String? = if (isWindows) findOnPath("powershell.exe") else findOnPath("pwsh")

    /**
     * Git for Windows' bash.exe, resolved explicitly; never a bare "bash" (which may be WSL's System32 launcher).
     * Walks up from `git --exec-path` looking for `<ancestor>\bin\bash.exe`, then tries `%ProgramFiles%\Git\bin\bash.exe`.
     */
    fun gitBash(): String? {
        if (!isWindows) return null
        val candidates = ArrayList<Path>()
        try {
            val p = ProcessBuilder("git", "--exec-path").redirectErrorStream(true).start()
            val out = p.inputStream.readBytes().toString(Charsets.UTF_8).trim()
            if (p.waitFor(20, TimeUnit.SECONDS) && p.exitValue() == 0 && out.isNotEmpty()) {
                var dir: Path? = Path.of(out)
                while (dir != null) {
                    candidates.add(dir.resolve("bin").resolve("bash.exe"))
                    dir = dir.parent
                }
            }
        } catch (_: Exception) {
        }
        for (pf in listOf("ProgramW6432", "ProgramFiles")) {
            System.getenv(pf)?.let { candidates.add(Path.of(it, "Git", "bin", "bash.exe")) }
        }
        return candidates.firstOrNull { c ->
            Files.isRegularFile(c) && !c.toString().contains(Regex("(?i)[\\\\/](System32|SysWOW64|WindowsApps)[\\\\/]"))
        }?.toString()
    }
}
