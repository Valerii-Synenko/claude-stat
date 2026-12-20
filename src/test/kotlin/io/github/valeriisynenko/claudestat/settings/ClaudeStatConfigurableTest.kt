package io.github.valeriisynenko.claudestat.settings

import com.intellij.openapi.options.ConfigurationException
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import io.github.valeriisynenko.claudestat.data.ClaudePaths
import io.github.valeriisynenko.claudestat.logic.ColorStops
import java.nio.file.Files

class ClaudeStatConfigurableTest : BasePlatformTestCase() {
    private fun configurable(): ClaudeStatConfigurable {
        val home = Files.createTempDirectory("claude-stat-settings")
        return ClaudeStatConfigurable(ClaudePaths(emptyMap(), home))
    }

    fun testApplyWritesValidStops() {
        val c = configurable()
        c.createComponent()
        c.setStops(ColorStops(60, 80, 90), ColorStops(70, 85, 95))
        assertTrue(c.isModified)
        c.apply()
        val s = ClaudeStatSettings.getInstance()
        assertEquals(ColorStops(60, 80, 90), s.contextStops)
        assertEquals(ColorStops(70, 85, 95), s.limitStops)
        c.disposeUIResources()
    }

    private fun assertRejected(ctx: ColorStops, lim: ColorStops) {
        val s = ClaudeStatSettings.getInstance()
        val beforeCtx = s.contextStops
        val beforeLim = s.limitStops
        val c = configurable()
        c.createComponent()
        c.setStops(ctx, lim)
        try {
            c.apply()
            fail("expected ConfigurationException")
        } catch (_: ConfigurationException) {
        }
        assertEquals(beforeCtx, s.contextStops)
        assertEquals(beforeLim, s.limitStops)
        c.disposeUIResources()
    }

    fun testApplyRejectsOutOfOrderStops() = assertRejected(ColorStops(85, 80, 95), ColorStops(75, 90, 97))

    fun testApplyRejectsEqualStops() = assertRejected(ColorStops(70, 85, 95), ColorStops(90, 90, 97))

    fun testClearedFieldIsRejectedNotSavedAsPartialValue() {
        val s = ClaudeStatSettings.getInstance()
        val before = s.contextStops
        val c = configurable()
        c.createComponent()
        c.typeInto(0, "7")
        c.typeInto(0, "")
        try {
            c.apply()
            fail("expected ConfigurationException")
        } catch (_: ConfigurationException) {
        }
        assertEquals(before, s.contextStops)
        c.disposeUIResources()
    }

    fun testRejectsHidingBothBarAndPercent() {
        val s = ClaudeStatSettings.getInstance()
        val before = s.barDisplay
        val c = configurable()
        c.createComponent()
        c.setBarDisplay(io.github.valeriisynenko.claudestat.ui.BarDisplay(bar = false, percent = false))
        try {
            c.apply()
            fail("expected ConfigurationException")
        } catch (_: ConfigurationException) {
        }
        assertEquals(before, s.barDisplay)
        c.disposeUIResources()
    }

    fun testSavesDisplayAndRows() {
        val c = configurable()
        c.createComponent()
        c.setBarDisplay(io.github.valeriisynenko.claudestat.ui.BarDisplay(bar = false, percent = true))
        c.setContextRows(io.github.valeriisynenko.claudestat.ui.ContextRows(cost = false, tokens = false, subagents = false))
        c.apply()
        val s = ClaudeStatSettings.getInstance()
        assertEquals(io.github.valeriisynenko.claudestat.ui.BarDisplay(bar = false, percent = true), s.barDisplay)
        assertEquals(io.github.valeriisynenko.claudestat.ui.ContextRows(cost = false, tokens = false, subagents = false), s.contextRows)
        c.disposeUIResources()
    }

    fun testSavesRingStyle() {
        val ring = io.github.valeriisynenko.claudestat.ui.BarDisplay(style = io.github.valeriisynenko.claudestat.ui.BarStyle.RING)
        val c = configurable()
        c.createComponent()
        c.setBarDisplay(ring)
        assertTrue(c.isModified)
        c.apply()
        val s = ClaudeStatSettings.getInstance()
        assertEquals(ring, s.barDisplay)
        c.setBarDisplay(io.github.valeriisynenko.claudestat.ui.BarDisplay())
        c.apply()
        c.disposeUIResources()
    }

    fun testSavesSubagentRows() {
        val c = configurable()
        c.createComponent()
        c.setSubagentRows(io.github.valeriisynenko.claudestat.ui.SubagentRows(cost = false, used = false))
        assertTrue(c.isModified)
        c.apply()
        assertEquals(io.github.valeriisynenko.claudestat.ui.SubagentRows(cost = false, used = false), ClaudeStatSettings.getInstance().subagentRows)
        c.disposeUIResources()
    }

    private fun factory(id: String) =
        com.intellij.openapi.wm.StatusBarWidgetFactory.EP_NAME.extensionList.first { it.id == id }

    fun testHidingSevenDayWidgetMakesItUnavailable() {
        val c = configurable()
        c.createComponent()
        c.setVisibleWidgets(context = true, fiveHour = true, sevenDay = false)
        c.apply()
        assertTrue(factory("ClaudeStat.Context").isAvailable(project))
        assertTrue(factory("ClaudeStat.FiveHour").isAvailable(project))
        assertFalse(factory("ClaudeStat.SevenDay").isAvailable(project))
        c.setVisibleWidgets(context = true, fiveHour = true, sevenDay = true)
        c.apply()
        assertTrue(factory("ClaudeStat.SevenDay").isAvailable(project))
        c.disposeUIResources()
    }

    fun testApplyRejectsOutOfRange() = assertRejected(ColorStops(0, 50, 60), ColorStops(75, 90, 97))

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
