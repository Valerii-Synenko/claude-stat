package io.github.valeriisynenko.claudestat.ui

import com.intellij.ide.ui.UISettings
import com.intellij.icons.AllIcons
import com.intellij.openapi.ui.popup.IconButton
import com.intellij.openapi.ui.popup.JBPopup
import io.github.valeriisynenko.claudestat.ClaudeStatBundle
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.ui.popup.JBPopupListener
import com.intellij.openapi.ui.popup.LightweightWindowEvent
import com.intellij.ui.JBColor
import com.intellij.ui.awt.RelativePoint
import com.intellij.ui.components.JBLabel
import com.intellij.util.ui.JBFont
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import java.awt.Color
import java.awt.Dimension
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import javax.swing.JComponent

internal sealed interface Segment {
    data class Text(val text: String, val color: Color? = null) : Segment
    data class Bar(val percent: Int, val color: Color) : Segment
}

internal object WidgetColors {
    val BAR_TRACK: Color = JBColor(Color(0xDFE1E5), Color(0x43454A))

    private val LIGHT = intArrayOf(0x59A869, 0xE0B84F, 0xE67E22, 0xF75464)
    private val DARK = intArrayOf(0x5FB870, 0xE5C04A, 0xEB8A35, 0xF07A84)

    /** Colour at a palette position (0 green, 1 yellow, 2 orange, 3 red); light/dark resolved at paint time. */
    fun at(position: Double): JBColor = JBColor(mix(LIGHT, position), mix(DARK, position))

    private fun mix(stops: IntArray, position: Double): Color {
        val p = position.coerceIn(0.0, 3.0)
        val i = minOf(p.toInt(), 2)
        val t = p - i
        val a = Color(stops[i])
        val b = Color(stops[i + 1])
        fun ch(x: Int, y: Int) = Math.round(x + (y - x) * t).toInt()
        return Color(ch(a.red, b.red), ch(a.green, b.green), ch(a.blue, b.blue))
    }
}

/** Paints a row of text and bar segments; stale → gray italic text. */
internal class SegmentsComponent : JComponent() {
    private var segments: List<Segment> = emptyList()
    private var stale = false

    init {
        isOpaque = false
        border = JBUI.Borders.empty(0, 6)
    }

    private var detailsHtml = ""
    private var detailsTitle = ""
    private var popup: JBPopup? = null
    private var popupLabel: JBLabel? = null
    private var lastClosedAt = 0L
    private val popupGap get() = JBUI.scale(6)

    fun update(segments: List<Segment>, stale: Boolean, tooltipHtml: String, title: String) {
        this.segments = segments
        this.stale = stale
        detailsHtml = tooltipHtml
        detailsTitle = title
        popupLabel?.text = tooltipHtml
        popup?.takeIf { it.isVisible }?.let { p ->
            // Content changed while open: resize and re-anchor so the popup stays centred just above the widget.
            p.pack(true, true)
            p.setLocation(RelativePoint(this, PopupPlacement.above(width, p.size, popupGap)).screenPoint)
        }
        revalidate()
        repaint()
    }

    /** Opens the details popup above the widget, or closes it when it is open (click, not hover). */
    fun togglePopup() {
        popup?.takeIf { it.isVisible }?.let { it.cancel(); return }
        // The click that closed the popup via "click outside" must not immediately reopen it.
        if (System.currentTimeMillis() - lastClosedAt < 250) return
        val label = JBLabel(detailsHtml).apply {
            font = JBFont.label().biggerOn(1f)
            border = JBUI.Borders.empty(2, 12, 10, 12)
        }
        // Same chrome as the status bar's own popups (e.g. Line Separator): titled header, rounded corners.
        val p = JBPopupFactory.getInstance()
            .createComponentPopupBuilder(label, null)
            .setTitle(detailsTitle)
            .setCancelButton(IconButton(ClaudeStatBundle.message("popup.close"), AllIcons.Actions.Close, AllIcons.Actions.CloseHovered))
            .setRequestFocus(false)
            .setFocusable(false)
            .setCancelOnClickOutside(true)
            .setMovable(false)
            .setResizable(false)
            .createPopup()
        p.addListener(object : JBPopupListener {
            override fun onClosed(event: LightweightWindowEvent) {
                lastClosedAt = System.currentTimeMillis()
                popup = null
                popupLabel = null
            }
        })
        popup = p
        popupLabel = label
        p.show(RelativePoint(this, PopupPlacement.above(width, p.content.preferredSize, popupGap)))
        // The header adds height; re-anchor with the real size so the popup sits just above the widget.
        p.setLocation(RelativePoint(this, PopupPlacement.above(width, p.size, popupGap)).screenPoint)
    }

    fun closePopup() {
        popup?.cancel()
    }

    private fun textFont(): Font {
        val base = JBFont.label()
        return if (stale) base.deriveFont(Font.ITALIC) else base
    }

    private val gap get() = JBUI.scale(4)
    private val barWidth get() = JBUI.scale(44)
    private val barHeight get() = JBUI.scale(6)

    override fun getPreferredSize(): Dimension {
        val fm = getFontMetrics(textFont())
        val w = segments.sumOf {
            when (it) {
                is Segment.Text -> fm.stringWidth(it.text)
                is Segment.Bar -> barWidth
            }
        } + gap * maxOf(segments.size - 1, 0)
        val ins = insets
        return Dimension(w + ins.left + ins.right, fm.height + ins.top + ins.bottom)
    }

    override fun getMinimumSize(): Dimension = preferredSize

    override fun paintComponent(g: Graphics) {
        val g2 = g.create() as Graphics2D
        try {
            UISettings.setupAntialiasing(g2)
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            val font = textFont()
            g2.font = font
            val fm = g2.fontMetrics
            val ins = insets
            var x = ins.left
            val baseline = (height - fm.height) / 2 + fm.ascent
            val gray = UIUtil.getContextHelpForeground()
            for (s in segments) {
                when (s) {
                    is Segment.Text -> {
                        g2.color = if (stale) gray else s.color ?: foreground ?: UIUtil.getLabelForeground()
                        g2.drawString(s.text, x, baseline)
                        x += fm.stringWidth(s.text)
                    }
                    is Segment.Bar -> {
                        val y = (height - barHeight) / 2
                        val arc = barHeight
                        g2.color = WidgetColors.BAR_TRACK
                        g2.fillRoundRect(x, y, barWidth, barHeight, arc, arc)
                        val fill = barWidth * s.percent.coerceIn(0, 100) / 100
                        if (fill > 0) {
                            g2.color = if (stale) gray else s.color
                            g2.fillRoundRect(x, y, fill, barHeight, arc, arc)
                        }
                        x += barWidth
                    }
                }
                x += gap
            }
        } finally {
            g2.dispose()
        }
    }
}
