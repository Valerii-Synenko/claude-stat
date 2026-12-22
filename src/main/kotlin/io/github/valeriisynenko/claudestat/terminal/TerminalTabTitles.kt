package io.github.valeriisynenko.claudestat.terminal

import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Key
import com.intellij.openapi.wm.ToolWindowManager
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Names the user gave Terminal tabs (tab menu → Rename Session), keyed by the pid of the tab's shell.
 * The Terminal plugin is accessed by reflection only (reworked terminal); never throws.
 */
object TerminalTabTitles {
    private const val TERMINAL_TOOL_WINDOW_ID = "Terminal"
    private const val TAB_KEY = "TerminalToolWindowTab"
    private const val MAX_DEPTH = 16
    private val warned = AtomicBoolean(false)

    /** Call on the EDT. Empty when the Terminal is absent, classic, or has no renamed tabs. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun read(project: Project): Map<Long, String> {
        val out = HashMap<Long, String>()
        try {
            val window = ToolWindowManager.getInstance(project).getToolWindow(TERMINAL_TOOL_WINDOW_ID) ?: return out
            @Suppress("UNCHECKED_CAST")
            val key = Key.findKeyByName(TAB_KEY) as? Key<Any> ?: return out
            for (content in window.contentManager.contents) {
                val view = content.getUserData(key)?.let { call(it, "getView") } ?: continue
                val title = call(view, "getTitle")?.let { call(it, "getUserDefinedTitle") } as? String
                if (title.isNullOrBlank()) continue
                val options = (call(view, "getStartupOptionsDeferred") as? Deferred<*>)?.takeIf { it.isCompleted } ?: continue
                val pid = options.getCompleted()?.let { call(it, "getPid") } as? Long ?: continue
                out[pid] = title
            }
        } catch (e: Throwable) {
            if (e is VirtualMachineError) throw e
            if (warned.compareAndSet(false, true)) logger<TerminalTabTitles>().debug("Terminal tab titles unavailable", e)
        }
        return out
    }

    /** The title of the tab whose shell is [pid] or one of its ancestors, or null. */
    fun titleFor(pid: Long, titles: Map<Long, String>, parentOf: (Long) -> Long? = ::parentPid): String? {
        if (titles.isEmpty()) return null
        var current: Long? = pid
        repeat(MAX_DEPTH) {
            val p = current ?: return null
            titles[p]?.let { return it }
            current = parentOf(p)
        }
        return null
    }

    private fun parentPid(pid: Long): Long? =
        ProcessHandle.of(pid).flatMap { it.parent() }.map { it.pid() }.orElse(null)

    private fun call(target: Any, method: String): Any? {
        val m = target.javaClass.methods.firstOrNull { it.name == method && it.parameterCount == 0 } ?: return null
        m.isAccessible = true
        return m.invoke(target)
    }
}
