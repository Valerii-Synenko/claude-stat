package io.github.valeriisynenko.claudestat

import com.intellij.openapi.util.JDOMUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Properties

class PluginDescriptorTest {
    private fun bundle(name: String) = Properties().apply {
        PluginDescriptorTest::class.java.classLoader.getResourceAsStream("messages/$name.properties")!!.reader(Charsets.UTF_8).use { load(it) }
    }

    @Test fun iconsExistAndAre40px() {
        for (file in listOf("META-INF/pluginIcon.svg", "META-INF/pluginIcon_dark.svg")) {
            val stream = javaClass.classLoader.getResourceAsStream(file)
            assertNotNull("$file missing", stream)
            val root = stream!!.use { JDOMUtil.load(it) }
            assertEquals("40", root.getAttributeValue("width"))
            assertEquals("40", root.getAttributeValue("height"))
        }
    }

    @Test fun nameIsStatClaude() {
        for (b in listOf(bundle("ClaudeStatBundle"), bundle("ClaudeStatBundle_uk"))) {
            assertEquals("Stat Claude", b.getProperty("plugin.name"))
            assertEquals("Stat Claude", b.getProperty("settings.title"))
        }
    }

    @Test fun ukrainianStatusNamesTheUkrainianButton() {
        val uk = bundle("ClaudeStatBundle_uk")
        assertTrue(uk.getProperty("settings.status.notConnected").contains(uk.getProperty("settings.connect")))
    }

    /** A lone '&' is a mnemonic marker in display names and silently disappears. */
    @Test fun noLoneAmpersandInBundles() {
        for (b in listOf(bundle("ClaudeStatBundle"), bundle("ClaudeStatBundle_uk"))) {
            for ((k, v) in b) assertTrue("$k = $v", !Regex("&(?!&)").containsMatchIn(v.toString()))
        }
    }
}
