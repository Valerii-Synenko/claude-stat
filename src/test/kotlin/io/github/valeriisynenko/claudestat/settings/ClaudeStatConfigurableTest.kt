package io.github.valeriisynenko.claudestat.settings

import com.intellij.openapi.options.ConfigurationException
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import io.github.valeriisynenko.claudestat.data.ClaudePaths
import io.github.valeriisynenko.claudestat.logic.Thresholds
import java.nio.file.Files

class ClaudeStatConfigurableTest : BasePlatformTestCase() {
    private fun configurable(): ClaudeStatConfigurable {
        val home = Files.createTempDirectory("claude-stat-settings")
        return ClaudeStatConfigurable(ClaudePaths(emptyMap(), home))
    }

    fun testApplyWritesValidThresholds() {
        val c = configurable()
        c.createComponent()
        c.setThresholds(ctxWarn = 60, ctxCritical = 80, limWarn = 50, limCritical = 95)
        assertTrue(c.isModified)
        c.apply()
        val s = ClaudeStatSettings.getInstance()
        assertEquals(Thresholds(60, 80), s.contextThresholds)
        assertEquals(Thresholds(50, 95), s.limitThresholds)
        c.disposeUIResources()
    }

    fun testApplyRejectsWarnNotBelowCriticalAndSavesNothing() {
        val s = ClaudeStatSettings.getInstance()
        val beforeCtx = s.contextThresholds
        val beforeLim = s.limitThresholds
        val c = configurable()
        c.createComponent()
        c.setThresholds(ctxWarn = 40, ctxCritical = 50, limWarn = 90, limCritical = 90)
        try {
            c.apply()
            fail("expected ConfigurationException")
        } catch (_: ConfigurationException) {
        }
        assertEquals(beforeCtx, s.contextThresholds)
        assertEquals(beforeLim, s.limitThresholds)
        c.disposeUIResources()
    }

    fun testReplacedExternallyOffersReconnectAndKeep() {
        val home = Files.createTempDirectory("claude-stat-settings")
        val paths = ClaudePaths(emptyMap(), home)
        Files.createDirectories(paths.dataDir)
        Files.writeString(paths.settingsFile, """{"statusLine":{"type":"command","command":"mine"}}""")
        Files.writeString(paths.originalStatusLineFile, """{"type":"command","command":"old"}""")
        val c = ClaudeStatConfigurable(paths)
        c.createComponent()
        assertTrue(c.keepButtonVisible())
        c.disposeUIResources()
    }

    fun testNotConnectedHidesKeep() {
        val c = configurable()
        c.createComponent()
        assertFalse(c.keepButtonVisible())
        c.disposeUIResources()
    }
}
