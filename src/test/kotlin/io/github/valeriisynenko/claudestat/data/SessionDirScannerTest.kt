package io.github.valeriisynenko.claudestat.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.time.Duration
import java.time.Instant

class SessionDirScannerTest {
    @get:Rule val tmp = TemporaryFolder()

    private val now = Instant.now()
    private fun json(id: String, pct: Int = 5) =
        """{"session_id":"$id","context_window":{"used_percentage":$pct,"context_window_size":1000000}}"""

    private fun write(dir: Path, name: String, text: String, mtime: Instant = now): Path {
        val f = dir.resolve(name)
        Files.writeString(f, text)
        Files.setLastModifiedTime(f, FileTime.from(mtime))
        return f
    }

    @Test
    fun newFileAppears() {
        val dir = tmp.newFolder().toPath()
        write(dir, "a.json", json("a"))
        val r = SessionDirScanner(dir).scan(emptyMap(), now)
        assertEquals(setOf("a"), r.keys)
        assertEquals(5, r["a"]!!.contextPercent)
    }

    @Test
    fun brokenOverwriteKeepsPrevious() {
        val dir = tmp.newFolder().toPath()
        val scanner = SessionDirScanner(dir)
        write(dir, "a.json", json("a"), now.minusSeconds(10))
        val first = scanner.scan(emptyMap(), now)
        write(dir, "a.json", "{\"session_id\":\"a\",\"context_wi", now)
        val second = scanner.scan(first, now)
        assertEquals(first["a"], second["a"])
    }

    @Test
    fun updatedFileReparsed() {
        val dir = tmp.newFolder().toPath()
        val scanner = SessionDirScanner(dir)
        write(dir, "a.json", json("a", 5), now.minusSeconds(10))
        val first = scanner.scan(emptyMap(), now)
        write(dir, "a.json", json("a", 9), now)
        assertEquals(9, scanner.scan(first, now)["a"]!!.contextPercent)
    }

    @Test
    fun deletedFileRemoved() {
        val dir = tmp.newFolder().toPath()
        val scanner = SessionDirScanner(dir)
        val f = write(dir, "a.json", json("a"))
        val first = scanner.scan(emptyMap(), now)
        Files.delete(f)
        assertTrue(scanner.scan(first, now).isEmpty())
    }

    @Test
    fun tmpIgnored() {
        val dir = tmp.newFolder().toPath()
        write(dir, "a.json.tmp", json("a"))
        write(dir, "b.tmp", json("b"))
        assertTrue(SessionDirScanner(dir).scan(emptyMap(), now).isEmpty())
    }

    @Test
    fun oldFileDeleted() {
        val dir = tmp.newFolder().toPath()
        val f = write(dir, "old.json", json("old"), now.minus(Duration.ofDays(8)))
        write(dir, "new.json", json("new"))
        val r = SessionDirScanner(dir).scan(emptyMap(), now)
        assertEquals(setOf("new"), r.keys)
        assertFalse(Files.exists(f))
    }

    @Test
    fun missingDirEmpty() {
        val dir = tmp.root.toPath().resolve("nope")
        assertTrue(SessionDirScanner(dir).scan(emptyMap(), now).isEmpty())
    }

    @Test
    fun leftoverTmpFilesOlderThanAnHourAreDeleted() {
        val dir = tmp.newFolder().toPath()
        val old = write(dir, "a.json.tmp", "partial", now.minus(Duration.ofMinutes(61)))
        val fresh = write(dir, "b.json.tmp", "partial", now.minus(Duration.ofMinutes(5)))
        val r = SessionDirScanner(dir).scan(emptyMap(), now)
        assertTrue(r.isEmpty())
        assertFalse(Files.exists(old))
        assertTrue(Files.exists(fresh))
    }
}
