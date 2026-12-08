package io.github.valeriisynenko.claudestat.settings

import com.intellij.util.ui.JBUI
import io.github.valeriisynenko.claudestat.logic.ColorStops
import io.github.valeriisynenko.claudestat.logic.colorPosition
import io.github.valeriisynenko.claudestat.ui.WidgetColors
import java.awt.Dimension
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import javax.swing.JComponent

/** A strip showing the bar colour for every percent 0..100 with the given stops. */
internal class GradientPreview(private val stops: () -> ColorStops) : JComponent() {
    override fun getPreferredSize() = Dimension(JBUI.scale(300), JBUI.scale(8))

    override fun paintComponent(g: Graphics) {
        val g2 = g.create() as Graphics2D
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            val s = stops()
            val w = width
            for (x in 0 until w) {
                val percent = Math.round(x * 100.0 / (w - 1).coerceAtLeast(1)).toInt()
                g2.color = WidgetColors.at(colorPosition(percent, s))
                g2.fillRect(x, 0, 1, height)
            }
        } finally {
            g2.dispose()
        }
    }
}
