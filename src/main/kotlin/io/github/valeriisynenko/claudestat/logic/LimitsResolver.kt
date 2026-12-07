package io.github.valeriisynenko.claudestat.logic

import io.github.valeriisynenko.claudestat.data.LimitWindow
import io.github.valeriisynenko.claudestat.data.SessionSnapshot
import java.time.Instant

data class Limits(val fiveHour: LimitWindow?, val sevenDay: LimitWindow?, val updatedAt: Instant?)

object LimitsResolver {
    fun resolve(all: Collection<SessionSnapshot>, now: Instant): Limits {
        val best = all.filter { it.fiveHour != null || it.sevenDay != null }.maxByOrNull { it.updatedAt }
            ?: return Limits(null, null, null)
        fun live(w: LimitWindow?) = w?.takeIf { it.resetsAt.isAfter(now) }
        return Limits(live(best.fiveHour), live(best.sevenDay), best.updatedAt)
    }
}
