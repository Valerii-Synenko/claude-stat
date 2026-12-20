package io.github.valeriisynenko.claudestat.settings

import com.intellij.openapi.util.JDOMUtil
import com.intellij.util.xmlb.XmlSerializer
import io.github.valeriisynenko.claudestat.logic.ColorStops
import org.junit.Assert.assertEquals
import org.junit.Test

class ClaudeStatSettingsTest {
    @Test fun defaults() {
        val s = ClaudeStatSettings()
        assertEquals(ColorStops(70, 85, 95), s.contextStops)
        assertEquals(ColorStops(75, 90, 97), s.limitStops)
    }

    @Test fun oldThresholdKeysAreIgnored() {
        val xml = JDOMUtil.load("""<State><option name="ctxWarn" value="60"/><option name="limCritical" value="99"/></State>""")
        val state = XmlSerializer.deserialize(xml, ClaudeStatSettings.State::class.java)
        val s = ClaudeStatSettings()
        s.loadState(state)
        assertEquals(ColorStops(70, 85, 95), s.contextStops)
        assertEquals(ColorStops(75, 90, 97), s.limitStops)
    }

    @Test fun displayAndRowDefaults() {
        val s = ClaudeStatSettings()
        org.junit.Assert.assertEquals(io.github.valeriisynenko.claudestat.ui.BarDisplay(bar = true, percent = true), s.barDisplay)
        org.junit.Assert.assertEquals(io.github.valeriisynenko.claudestat.ui.ContextRows(), s.contextRows)
        org.junit.Assert.assertTrue(s.contextRows.subagents)
        org.junit.Assert.assertEquals(io.github.valeriisynenko.claudestat.ui.SubagentRows(), s.subagentRows)
        assertEquals(io.github.valeriisynenko.claudestat.ui.BarStyle.LINE, s.barDisplay.style)
    }

    @Test fun unknownBarStyleFallsBackToLine() {
        val xml = JDOMUtil.load("""<State><option name="barStyle" value="SPIRAL"/></State>""")
        val s = ClaudeStatSettings()
        s.loadState(XmlSerializer.deserialize(xml, ClaudeStatSettings.State::class.java))
        assertEquals(io.github.valeriisynenko.claudestat.ui.BarStyle.LINE, s.barDisplay.style)
    }

    @Test fun storedRingStyleIsRead() {
        val xml = JDOMUtil.load("""<State><option name="barStyle" value="RING"/></State>""")
        val s = ClaudeStatSettings()
        s.loadState(XmlSerializer.deserialize(xml, ClaudeStatSettings.State::class.java))
        assertEquals(io.github.valeriisynenko.claudestat.ui.BarStyle.RING, s.barDisplay.style)
    }
}
