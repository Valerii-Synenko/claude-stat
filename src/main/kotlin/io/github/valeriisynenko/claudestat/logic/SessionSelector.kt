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

    private fun under(raw: String?, canonicalRoot: Path): Boolean {
        if (raw.isNullOrBlank()) return false
        return try {
            canonical(Paths.get(raw)).startsWith(canonicalRoot)
        } catch (e: InvalidPathException) {
            false
        } catch (e: IOException) {
            false
        } catch (e: SecurityException) {
            false
        }
    }

    fun belongsTo(s: SessionSnapshot, projectRoot: Path): Boolean = inProject(projectRoot)(s)

    /** Ownership predicate with the project root canonicalised once; use it to filter many snapshots. */
    fun inProject(projectRoot: Path): (SessionSnapshot) -> Boolean {
        val root = try {
            canonical(projectRoot)
        } catch (e: InvalidPathException) {
            return { false }
        }
        return { s -> under(s.projectDir, root) || under(s.cwd, root) }
    }

    fun select(all: Collection<SessionSnapshot>, projectRoot: Path, preferredSessionId: String?): SessionSnapshot? =
        selectAmong(all.filter(inProject(projectRoot)), preferredSessionId)

    /** [mine] must already be filtered to the project's sessions. */
    fun selectAmong(mine: Collection<SessionSnapshot>, preferredSessionId: String?): SessionSnapshot? {
        if (preferredSessionId != null) {
            mine.firstOrNull { it.sessionId == preferredSessionId }?.let { return it }
        }
        // Without an explicit choice, prefer a session that has already reported usage over a fresh empty one.
        return mine.filter { it.contextPercent != null }.maxByOrNull { it.updatedAt } ?: mine.maxByOrNull { it.updatedAt }
    }

    /** The session to show while the Terminal tool window is focused: the best project session not started by Air. */
    fun selectTerminal(mine: Collection<SessionSnapshot>, airSessionIds: Set<String>): SessionSnapshot? =
        selectAmong(mine.filter { it.sessionId !in airSessionIds }, null)

    fun othersOverThreshold(
        all: Collection<SessionSnapshot>,
        projectRoot: Path,
        current: SessionSnapshot?,
        warn: Int,
        now: Instant,
    ): List<SessionSnapshot> = overThreshold(othersInProject(all, projectRoot, current), warn, now)

    /** Of already-selected [others], those updated within [OTHER_SESSION_WINDOW] with context >= [warn]. */
    fun overThreshold(others: Collection<SessionSnapshot>, warn: Int, now: Instant): List<SessionSnapshot> = others.filter {
        Duration.between(it.updatedAt, now) <= OTHER_SESSION_WINDOW && (it.contextPercent ?: -1) >= warn
    }

    fun othersInProject(
        all: Collection<SessionSnapshot>,
        projectRoot: Path,
        current: SessionSnapshot?,
    ): List<SessionSnapshot> = othersAmong(all.filter(inProject(projectRoot)), current)

    /** [mine] must already be filtered to the project's sessions; newest first, excluding [current]. */
    fun othersAmong(mine: Collection<SessionSnapshot>, current: SessionSnapshot?): List<SessionSnapshot> = mine
        .filter { it.sessionId != current?.sessionId }
        .sortedByDescending { it.updatedAt }
}
