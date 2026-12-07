package io.github.valeriisynenko.claudestat.logic

import io.github.valeriisynenko.claudestat.data.SessionSnapshot
import java.io.IOException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path
import java.nio.file.Paths
import java.time.Duration
import java.time.Instant

object SessionSelector {
    private fun canonical(p: Path): Path {
        val n = p.toAbsolutePath().normalize()
        return try {
            if (Files.exists(n)) n.toRealPath() else n
        } catch (e: IOException) {
            n
        } catch (e: SecurityException) {
            n
        }
    }

    private fun under(raw: String?, root: Path): Boolean {
        if (raw.isNullOrBlank()) return false
        return try {
            canonical(Paths.get(raw)).startsWith(canonical(root))
        } catch (e: InvalidPathException) {
            false
        } catch (e: IOException) {
            false
        } catch (e: SecurityException) {
            false
        }
    }

    fun belongsTo(s: SessionSnapshot, projectRoot: Path): Boolean =
        under(s.projectDir, projectRoot) || under(s.cwd, projectRoot)

    fun select(all: Collection<SessionSnapshot>, projectRoot: Path, preferredSessionId: String?): SessionSnapshot? {
        val mine = all.filter { belongsTo(it, projectRoot) }
        if (preferredSessionId != null) {
            mine.firstOrNull { it.sessionId == preferredSessionId }?.let { return it }
        }
        return mine.maxByOrNull { it.updatedAt }
    }

    fun othersOverThreshold(
        all: Collection<SessionSnapshot>,
        projectRoot: Path,
        current: SessionSnapshot?,
        warn: Int,
        now: Instant,
    ): List<SessionSnapshot> = othersInProject(all, projectRoot, current).filter {
        Duration.between(it.updatedAt, now) <= OTHER_SESSION_WINDOW && (it.contextPercent ?: -1) >= warn
    }

    fun othersInProject(
        all: Collection<SessionSnapshot>,
        projectRoot: Path,
        current: SessionSnapshot?,
    ): List<SessionSnapshot> = all
        .filter { it.sessionId != current?.sessionId && belongsTo(it, projectRoot) }
        .sortedByDescending { it.updatedAt }
}
