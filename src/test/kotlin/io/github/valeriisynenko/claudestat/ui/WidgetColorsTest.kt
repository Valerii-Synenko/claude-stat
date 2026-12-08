package io.github.valeriisynenko.claudestat.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Color

class WidgetColorsTest {
    private fun rgb(c: Color) = c.rgb and 0xFFFFFF

    @Test fun anchors() {
        assertEquals(0x59A869, rgb(WidgetColors.at(0.0)))
        assertEquals(0xE0B84F, rgb(WidgetColors.at(1.0)))
        assertEquals(0xE67E22, rgb(WidgetColors.at(2.0)))
        assertEquals(0xF75464, rgb(WidgetColors.at(3.0)))
    }

    @Test fun clampsOutOfRange() {
        assertEquals(0x59A869, rgb(WidgetColors.at(-1.0)))
        assertEquals(0xF75464, rgb(WidgetColors.at(9.0)))
    }

    @Test fun blendsBetweenYellowAndOrange() {
        val c = WidgetColors.at(1.5)
        val y = Color(0xE0B84F)
        val o = Color(0xE67E22)
        fun between(v: Int, a: Int, b: Int) = v > minOf(a, b) && v < maxOf(a, b)
        assertTrue(between(c.red, y.red, o.red))
        assertTrue(between(c.green, y.green, o.green))
        assertTrue(between(c.blue, y.blue, o.blue))
    }
}
