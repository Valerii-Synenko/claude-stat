package io.github.valeriisynenko.claudestat.ui

import com.intellij.ide.ui.UISettings
import com.intellij.icons.AllIcons
import com.intellij.openapi.actionSystem.ActionToolbar
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.impl.ActionButton
import com.intellij.openapi.options.ShowSettingsUtil
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.project.Project
import io.github.valeriisynenko.claudestat.settings.ClaudeStatConfigurable
import java.awt.BorderLayout
import java.awt.FlowLayout
import javax.swing.JPanel
import javax.swing.SwingConstants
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
import java.awt.BasicStroke
import java.awt.Color
import java.awt.geom.Arc2D
import java.awt.geom.Ellipse2D
import java.awt.Component
import java.awt.event.MouseEvent
import com.intellij.ide.IdeEventQueue
import java.awt.Dimension
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import javax.swing.JComponent

internal sealed interface Segment {
    data class Text(val text: String, val color: Color? = null) : Segment
    data class Bar(val percent: Int, val color: Color, val style: BarStyle = BarStyle.LINE) : Segment
}

/** A live component shown under the details text of a popup; disposed when the popup closes. */
internal interface PopupExtra {
    val component: JComponent

    /** True when [c] belongs to this extra or to a popup it opened. */
    fun owns(c: Component?): Boolean

    fun dispose()
}

/**
 * Builds a [PopupExtra] for a popup body of the given width; [relayout] re-packs the popup after a size change and
 * [closeHost] closes it (for a click outside both the popup and a popup the extra opened).
 */
internal typealias ExtraFactory = (width: Int, relayout: () -> Unit, closeHost: () -> Unit) -> PopupExtra?

private const val POPUP_PLACE = "StatClaudePopup"
internal val POPUP_BACKGROUND = JBColor.namedColor("Notification.background", JBColor(0xFFFFFF, 0x393B40))
internal val POPUP_FOREGROUND = JBColor.namedColor("Notification.foreground", JBColor(0x000000, 0xDFE1E5))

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
    private var extraKey: Any? = null
    private var extraFactory: ExtraFactory? = null
    private var popup: JBPopup? = null
    private var popupLabel: JBLabel? = null
    private var popupBody: JPanel? = null
    private var extra: PopupExtra? = null
    private var lastClosedAt = 0L
    private val popupGap get() = JBUI.scale(6)

    /**
     * [extraFactory] adds a live component under the details text (the Subagents list); it is rebuilt when [extraKey]
     * changes while the popup is open.
     */
    fun update(
        segments: List<Segment>,
        stale: Boolean,
        tooltipHtml: String,
        title: String,
        extraKey: Any? = null,
        extraFactory: ExtraFactory? = null,
    ) {
        this.segments = segments
        this.stale = stale
        detailsHtml = tooltipHtml
        detailsTitle = title
        val keyChanged = extraKey != this.extraKey
        this.extraKey = extraKey
        this.extraFactory = extraFactory
        popupLabel?.text = tooltipHtml
        if (keyChanged && popup?.isVisible == true) replaceExtra()
        relayoutPopup()
        revalidate()
        repaint()
    }

    /** Content changed while open: resize and re-anchor so the popup stays centred just above the widget. */
    private fun relayoutPopup() {
        popup?.takeIf { it.isVisible }?.let { p ->
            // pack() caps the height at the distance from the popup's top to the screen bottom, and this popup sits on
            // the status bar: move it up to the new height first, or a growing popup gets cut off.
            p.setLocation(RelativePoint(this, PopupPlacement.above(width, p.content.preferredSize, popupGap)).screenPoint)
            p.pack(true, true)
            p.setLocation(RelativePoint(this, PopupPlacement.above(width, p.size, popupGap)).screenPoint)
        }
    }

    private fun replaceExtra() {
        val body = popupBody ?: return
        extra?.let { body.remove(it.component); it.dispose() }
        extra = createExtra()
        extra?.let { body.add(it.component, BorderLayout.CENTER) }
        body.revalidate()
    }

    private fun createExtra(): PopupExtra? {
        val width = popupLabel?.preferredSize?.width ?: return null
        return extraFactory?.invoke(width, ::relayoutPopup, ::closePopup)
    }

    /** Opens the details popup above the widget, or closes it when it is open (click, not hover). */
    fun togglePopup() {
        popup?.takeIf { it.isVisible }?.let { it.cancel(); return }
        // The click that closed the popup via "click outside" must not immediately reopen it.
        if (System.currentTimeMillis() - lastClosedAt < 250) return
        val label = JBLabel(detailsHtml).apply {
            font = JBFont.label().biggerOn(1f)
            foreground = POPUP_FOREGROUND
            border = JBUI.Borders.empty(4, 12, 10, 12)
        }
        val body = JPanel(BorderLayout()).apply {
            isOpaque = false
            add(label, BorderLayout.NORTH)
        }
        popupLabel = label
        popupBody = body
        extra = createExtra()
        extra?.let { body.add(it.component, BorderLayout.CENTER) }
        val p = JBPopupFactory.getInstance()
            .createComponentPopupBuilder(popupFrame(detailsTitle, body, settingsAction(), ::closePopup), null)
            .setRequestFocus(false)
            .setFocusable(false)
            .setCancelOnClickOutside(true)
            // A click inside the subagent popup is "outside" this one, but must not close it.
            .setCancelCallback { !clickInsideExtra() }
            .setMovable(false)
            .setResizable(false)
            .createPopup()
        p.addListener(object : JBPopupListener {
            override fun onClosed(event: LightweightWindowEvent) {
                lastClosedAt = System.currentTimeMillis()
                extra?.dispose()
                extra = null
                popup = null
                popupLabel = null
                popupBody = null
            }
        })
        popup = p
        p.show(RelativePoint(this, PopupPlacement.above(width, p.content.preferredSize, popupGap)))
        // The header adds height; re-anchor with the real size so the popup sits just above the widget.
        p.setLocation(RelativePoint(this, PopupPlacement.above(width, p.size, popupGap)).screenPoint)
    }

    private fun clickInsideExtra(): Boolean {
        val e = IdeEventQueue.getInstance().trueCurrentEvent as? MouseEvent ?: return false
        return extra?.owns(e.component) == true
    }

    fun closePopup() {
        popup?.cancel()
    }

    private fun settingsAction() =
        object : DumbAwareAction(ClaudeStatBundle.message("popup.settings"), null, AllIcons.General.GearPlain) {
            override fun actionPerformed(e: AnActionEvent) {
                closePopup()
                ShowSettingsUtil.getInstance().showSettingsDialog(null as Project?, ClaudeStatConfigurable::class.java)
            }
        }

    private fun textFont(): Font {
        val base = JBFont.label()
        return if (stale) base.deriveFont(Font.ITALIC) else base
    }

    private val gap get() = JBUI.scale(4)
    private val barWidth get() = JBUI.scale(44)
    private val barHeight get() = JBUI.scale(6)
    private val ringSize get() = JBUI.scale(12)
    private val ringStroke get() = JBUI.scale(2).toFloat()

    private fun widthOf(b: Segment.Bar) = if (b.style == BarStyle.RING) ringSize else barWidth

    override fun getPreferredSize(): Dimension {
        val fm = getFontMetrics(textFont())
        val w = segments.sumOf {
            when (it) {
                is Segment.Text -> fm.stringWidth(it.text)
                is Segment.Bar -> widthOf(it)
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
                    is Segment.Bar -> if (s.style == BarStyle.RING) {
                        paintRing(g2, s, x, if (stale) gray else s.color)
                        x += ringSize
                    } else {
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

    /** Grey track circle, then the filled arc from 12 o'clock clockwise. */
    private fun paintRing(g2: Graphics2D, s: Segment.Bar, x: Int, color: Color) {
        val old = g2.stroke
        g2.stroke = BasicStroke(ringStroke, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        val inset = ringStroke / 2
        val d = ringSize - ringStroke
        val y = (height - ringSize) / 2
        val circle = Ellipse2D.Float(x + inset, y + inset, d, d)
        g2.color = WidgetColors.BAR_TRACK
        g2.draw(circle)
        val p = s.percent.coerceIn(0, 100)
        if (p > 0) {
            g2.color = color
            g2.draw(Arc2D.Float(circle.bounds2D, 90f, -360f * p / 100, Arc2D.OPEN))
        }
        g2.stroke = old
    }
}

/**
 * Notification-grey panel with our own header: a bright left-aligned title (as in IDE notifications), then
 * ⚙ ([settings], when given) and × ([close]) with the IDE's standard hover.
 */
internal fun popupFrame(title: String, body: JComponent, settings: AnAction?, close: () -> Unit): JComponent {
    val closeAction = object : DumbAwareAction(ClaudeStatBundle.message("popup.close"), null, AllIcons.Actions.Close) {
        override fun actionPerformed(e: AnActionEvent) = close()
    }
    fun button(a: AnAction) =
        ActionButton(a, a.templatePresentation.clone(), POPUP_PLACE, ActionToolbar.DEFAULT_MINIMUM_BUTTON_SIZE)
    val buttons = JPanel(FlowLayout(FlowLayout.RIGHT, 0, 0)).apply {
        isOpaque = false
        settings?.let { add(button(it)) }
        add(button(closeAction))
    }
    val titleLabel = JBLabel(title, SwingConstants.LEFT).apply {
        font = JBFont.label().biggerOn(1f).asBold()
        foreground = POPUP_FOREGROUND
    }
    val header = JPanel(BorderLayout()).apply {
        isOpaque = false
        border = JBUI.Borders.empty(6, 12, 0, 6)
        add(titleLabel, BorderLayout.CENTER)
        add(buttons, BorderLayout.EAST)
    }
    return JPanel(BorderLayout()).apply {
        background = POPUP_BACKGROUND
        add(header, BorderLayout.NORTH)
        add(body, BorderLayout.CENTER)
    }
}
