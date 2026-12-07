package io.github.valeriisynenko.claudestat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.util.Properties

class BundleParityTest {

    private fun load(name: String): Properties {
        val stream = javaClass.classLoader.getResourceAsStream(name)
            ?: error("Missing resource: $name")
        return Properties().also { props -> stream.use { props.load(it.reader(Charsets.UTF_8)) } }
    }

    @Test
    fun testSameKeys() {
        val en = load("messages/ClaudeStatBundle.properties").keys.map { it.toString() }.toSet()
        val uk = load("messages/ClaudeStatBundle_uk.properties").keys.map { it.toString() }.toSet()
        assertFalse(en.isEmpty())
        assertEquals(en, uk)
    }
}
