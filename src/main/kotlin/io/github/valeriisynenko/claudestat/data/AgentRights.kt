package io.github.valeriisynenko.claudestat.data

import java.nio.file.Files
import java.nio.file.Path

/** What a subagent was allowed to do, as far as it can be known from outside Claude Code. */
sealed interface AgentRights {
    /** Built into Claude Code; its tool set is not written anywhere we can read. */
    data object BuiltIn : AgentRights

    /** From the agent's `.md` frontmatter; `tools == null` means it inherits all tools. */
    data class Custom(val tools: List<String>?, val permissionMode: String?) : AgentRights

    /** A plugin agent, or no definition file found. */
    data object Unknown : AgentRights
}

object AgentRightsResolver {
    /** [agentDirs] in priority order (project first). Never throws. */
    fun resolve(agentType: String?, isBuiltIn: Boolean, agentDirs: List<Path>): AgentRights {
        if (isBuiltIn) return AgentRights.BuiltIn
        if (agentType.isNullOrBlank() || agentType.contains(':') || agentType.contains('/') || agentType.contains('\\')) {
            return AgentRights.Unknown
        }
        for (dir in agentDirs) {
            try {
                val f = dir.resolve("$agentType.md")
                if (Files.isRegularFile(f)) return parse(Files.readAllLines(f))
            } catch (_: Exception) {
            }
        }
        return AgentRights.Unknown
    }

    private fun parse(lines: List<String>): AgentRights.Custom {
        if (lines.firstOrNull()?.trim() != "---") return AgentRights.Custom(null, null)
        val end = lines.drop(1).indexOfFirst { it.trim() == "---" }.takeIf { it >= 0 }?.plus(1) ?: return AgentRights.Custom(null, null)
        val front = lines.subList(1, end)
        var tools: List<String>? = null
        var mode: String? = null
        var i = 0
        while (i < front.size) {
            val line = front[i]
            val key = line.substringBefore(':', "").trim()
            val value = line.substringAfter(':', "").trim()
            when (key) {
                "tools" -> if (value.isNotEmpty()) {
                    tools = value.removePrefix("[").removeSuffix("]").split(',').map(::unquote).filter { it.isNotEmpty() }
                } else {
                    val items = ArrayList<String>()
                    while (i + 1 < front.size && front[i + 1].trim().startsWith("- ")) {
                        items += unquote(front[++i].trim().removePrefix("- "))
                    }
                    tools = items
                }
                "permissionMode" -> mode = unquote(value).takeIf { it.isNotEmpty() }
            }
            i++
        }
        return AgentRights.Custom(tools, mode)
    }

    private fun unquote(s: String) = s.trim().removeSurrounding("\"").removeSurrounding("'").trim()
}
