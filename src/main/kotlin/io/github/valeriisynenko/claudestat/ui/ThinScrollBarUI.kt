package io.github.valeriisynenko.claudestat.ui

import com.intellij.ui.JBColor
import com.intellij.util.ui.JBUI
import java.awt.Color
import java.awt.Dimension
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.Rectangle
import java.awt.RenderingHints
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JScrollBar
import javax.swing.plaf.basic.BasicScrollBarUI

/**
 * Always-visible thin scroll bar: a rounded thumb on a transparent track, no arrow buttons. Built on public Swing API,
 * unlike the IDE's own non-overlay scroll bar UI, which is internal.
 */
internal class ThinScrollBarUI : BasicScrollBarUI() {
    override fun getPreferredSize(c: JComponent): Dimension {
        val t = JBUI.scale(THICKNESS)
        return if (scrollbar.orientation == JScrollBar.VERTICAL) Dimension(t, 0) else Dimension(0, t)
    }

    override fun createDecreaseButton(orientation: Int): JButton = noButton()
    override fun createIncreaseButton(orientation: Int): JButton = noButton()

    override fun paintTrack(g: Graphics, c: JComponent, trackBounds: Rectangle) = Unit

    override fun paintThumb(g: Graphics, c: JComponent, r: Rectangle) {
        if (r.isEmpty || !scrollbar.isEnabled) return
        val g2 = g.create() as Graphics2D
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.color = if (isThumbRollover || isDragging) THUMB_HOVER else THUMB
            val pad = JBUI.scale(1)
            val w = r.width - 2 * pad
            val h = r.height - 2 * pad
            val arc = minOf(w, h)
            g2.fillRoundRect(r.x + pad, r.y + pad, w, h, arc, arc)
        } finally {
            g2.dispose()
        }
    }

    private fun noButton() = JButton().apply {
        preferredSize = Dimension(0, 0)
        minimumSize = Dimension(0, 0)
        maximumSize = Dimension(0, 0)
    }

    companion object {
        const val THICKNESS = 6
        private val THUMB = JBColor(Color(0, 0, 0, 0x50), Color(255, 255, 255, 0x50))
        private val THUMB_HOVER = JBColor(Color(0, 0, 0, 0x80), Color(255, 255, 255, 0x80))
    }
}
