package io.github.valeriisynenko.claudestat.data

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.time.Instant

class SessionDirScanner(private val dir: Path, private val maxAge: Duration = Duration.ofDays(7)) {
    /** Returns the full current map; keeps the previous snapshot when a file fails to parse; deletes files older than maxAge. Never throws. */
    fun scan(previous: Map<String, SessionSnapshot>, now: Instant): Map<String, SessionSnapshot> {
        deleteLeftoverTmp(now)
        val files = try {
            Files.newDirectoryStream(dir, "*.json").use { it.toList() }
        } catch (e: Exception) {
            return emptyMap()
        }
        val result = LinkedHashMap<String, SessionSnapshot>()
        for (file in files) {
            val id = file.fileName.toString().removeSuffix(".json")
            val old = previous[id]
            try {
                val mtime = Files.getLastModifiedTime(file).toInstant()
                if (Duration.between(mtime, now) > maxAge) {
                    try { Files.deleteIfExists(file) } catch (_: Exception) {}
                    continue
                }
                if (old != null && old.updatedAt == mtime) {
                    result[id] = old
                    continue
                }
                val text = String(Files.readAllBytes(file), StandardCharsets.UTF_8)
                val parsed = SnapshotParser.parse(text, mtime)
                if (parsed != null) result[id] = parsed else if (old != null) result[id] = old
            } catch (e: Exception) {
                if (old != null) result[id] = old
            }
        }
        return result
    }

    /** A bridge killed between write and rename leaves `<id>.json.tmp`; drop those after an hour. */
    private fun deleteLeftoverTmp(now: Instant) {
        try {
            Files.newDirectoryStream(dir, "*.json.tmp").use { stream ->
                for (f in stream) {
                    try {
                        if (Duration.between(Files.getLastModifiedTime(f).toInstant(), now) > TMP_MAX_AGE) Files.deleteIfExists(f)
                    } catch (_: Exception) {
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    private companion object {
        val TMP_MAX_AGE: Duration = Duration.ofHours(1)
    }
}
