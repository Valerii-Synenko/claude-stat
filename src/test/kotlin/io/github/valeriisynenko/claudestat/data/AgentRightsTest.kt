package io.github.valeriisynenko.claudestat.data

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path

class AgentRightsTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun dir(name: String, vararg agents: Pair<String, String>): Path {
        val d = tmp.root.toPath().resolve(name)
        Files.createDirectories(d)
        for ((n, text) in agents) Files.writeString(d.resolve("$n.md"), text)
        return d
    }

    @Test
    fun builtIn() = assertEquals(AgentRights.BuiltIn, AgentRightsResolver.resolve("general-purpose", true, emptyList()))

    @Test
    fun customCommaTools() {
        val d = dir("p", "rev" to "---\nname: rev\ntools: Read, Grep, Glob\npermissionMode: plan\n---\nBody")
        assertEquals(AgentRights.Custom(listOf("Read", "Grep", "Glob"), "plan"), AgentRightsResolver.resolve("rev", false, listOf(d)))
    }

    @Test
    fun customYamlListTools() {
        val d = dir("p", "rev" to "---\ntools:\n  - Read\n  - \"Bash\"\nmodel: haiku\n---\n")
        assertEquals(AgentRights.Custom(listOf("Read", "Bash"), null), AgentRightsResolver.resolve("rev", false, listOf(d)))
    }

    @Test
    fun customWithoutToolsInherits() {
        val d = dir("p", "rev" to "---\nname: rev\ndescription: \"x\"\n---\n")
        assertEquals(AgentRights.Custom(null, null), AgentRightsResolver.resolve("rev", false, listOf(d)))
    }

    @Test
    fun projectDirWins() {
        val project = dir("p", "rev" to "---\ntools: Read\n---\n")
        val user = dir("u", "rev" to "---\ntools: Bash\n---\n")
        assertEquals(AgentRights.Custom(listOf("Read"), null), AgentRightsResolver.resolve("rev", false, listOf(project, user)))
    }

    @Test
    fun pluginAgentUnknown() =
        assertEquals(AgentRights.Unknown, AgentRightsResolver.resolve("superpowers:reviewer", false, listOf(dir("p"))))

    @Test
    fun missingFileUnknown() = assertEquals(AgentRights.Unknown, AgentRightsResolver.resolve("rev", false, listOf(dir("p"))))

    @Test
    fun nullTypeUnknown() = assertEquals(AgentRights.Unknown, AgentRightsResolver.resolve(null, false, listOf(dir("p"))))

    @Test
    fun noFrontmatterIsCustomInherit() {
        val d = dir("p", "rev" to "Just a prompt")
        assertEquals(AgentRights.Custom(null, null), AgentRightsResolver.resolve("rev", false, listOf(d)))
    }
}
