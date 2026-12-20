package io.github.valeriisynenko.claudestat.ui

import com.intellij.ide.IdeEventQueue
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.popup.JBPopup
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.ui.popup.JBPopupListener
import com.intellij.openapi.ui.popup.LightweightWindowEvent
import com.intellij.openapi.util.IconLoader
import com.intellij.ui.AnimatedIcon
import com.intellij.ui.CollectionListModel
import com.intellij.ui.JBColor
import com.intellij.ui.ScreenUtil
import com.intellij.ui.awt.RelativePoint
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.JBFont
import com.intellij.util.ui.JBUI
import io.github.valeriisynenko.claudestat.data.SubagentInfo
import kotlinx.coroutines.Job
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Component
import java.awt.Cursor
import java.awt.Dimension
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.Point
import java.awt.Rectangle
import java.awt.RenderingHints
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.nio.file.Path
import java.time.Instant
import javax.swing.JComponent
import javax.swing.JList
import javax.swing.JPanel
import javax.swing.JScrollBar
import javax.swing.ListCellRenderer
import javax.swing.ListSelectionModel
import javax.swing.ScrollPaneConstants
import javax.swing.SwingUtilities

private val SUBAGENT_ICON = IconLoader.getIcon("/icons/subagent.svg", SubagentsPanel::class.java)

// Popup.separatorColor matches the notification-grey background in some themes, which hides the line.
private val SEPARATOR_COLOR = JBColor(0xDFE1E5, 0x4E5157)

/**
 * The Subagents section of the Context Window popup: a separator, "Subagents (n)", a scrollable list of agent names
 * and, on click, a side popup with that agent's details. Watches the session's `subagents/` directory only while it
 * exists (popup open).
 */
internal class SubagentsPanel(
    project: Project,
    dir: Path,
    agentDirs: List<Path>,
    private val rows: SubagentRows,
    bodyWidth: Int,
    private val relayout: () -> Unit,
    private val closeHost: () -> Unit,
) : PopupExtra {
    private val width = maxOf(bodyWidth, JBUI.scale(MIN_WIDTH))

    private val header = JBLabel().apply {
        font = JBFont.label().biggerOn(1f).asBold()
        foreground = POPUP_FOREGROUND
        border = JBUI.Borders.empty(0, 12, 4, 12)
    }
    private val model = CollectionListModel<SubagentInfo>()
    private var hovered = -1
    private val list = object : JBList<SubagentInfo>(model) {
        // Only for names cut off with "…".
        override fun getToolTipText(e: MouseEvent): String? = rowAt(e.point)?.takeIf { i ->
            cellRenderer.getListCellRendererComponent(this, model.getElementAt(i), i, false, false).preferredSize.width > width
        }?.let { model.getElementAt(it).name }

        override fun getScrollableTracksViewportWidth() = true
    }.apply {
        selectionMode = ListSelectionModel.SINGLE_SELECTION
        isOpaque = false
        background = POPUP_BACKGROUND
        putClientProperty(AnimatedIcon.ANIMATION_IN_RENDERER_ALLOWED, true)
        cellRenderer = Renderer()
    }

    // The default macOS scroll bar is an overlay that only shows while scrolling; a permanent one tells the user that
    // more agents are below.
    private val scroll = JBScrollPane(list).apply {
        horizontalScrollBarPolicy = ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER
        verticalScrollBar = object : JScrollBar(VERTICAL) {
            override fun updateUI() = setUI(ThinScrollBarUI())
        }.apply { isOpaque = false }
        border = JBUI.Borders.empty()
        isOpaque = false
        viewport.isOpaque = false
    }

    override val component: JComponent = JPanel(BorderLayout()).apply {
        isOpaque = false
        border = JBUI.Borders.emptyBottom(6)
        add(JPanel(BorderLayout()).apply {
            isOpaque = false
            add(Separator(), BorderLayout.NORTH)
            add(header, BorderLayout.CENTER)
        }, BorderLayout.NORTH)
        add(scroll, BorderLayout.CENTER)
        isVisible = false
    }

    private var side: JBPopup? = null
    private var sideLabel: JBLabel? = null
    private var sideId: String? = null
    /** Set while we close the side popup ourselves (×, re-click, another agent), so the outside-click rule is skipped. */
    private var closingOnPurpose = false
    private val job: Job = ProjectSessionTracker.getInstance(project).collectOnEdt(
        ProjectSessionTracker.getInstance(project).subagents(dir, agentDirs),
        ::render,
    )

    init {
        val mouse = object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                val i = rowAt(e.point) ?: return
                val agent = model.getElementAt(i)
                if (agent.id == sideId) closeSide() else openSide(agent, i)
            }

            override fun mouseMoved(e: MouseEvent) = hover(rowAt(e.point) ?: -1)

            override fun mouseExited(e: MouseEvent) = hover(-1)
        }
        list.addMouseListener(mouse)
        list.addMouseMotionListener(mouse)
    }

    private fun rowAt(p: Point): Int? =
        list.locationToIndex(p).takeIf { it >= 0 && list.getCellBounds(it, it)?.contains(p) == true }

    private fun hover(i: Int) {
        if (i == hovered) return
        hovered = i
        list.cursor = if (i >= 0) Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) else Cursor.getDefaultCursor()
        list.repaint()
    }

    private fun render(agents: List<SubagentInfo>) {
        val wasVisible = component.isVisible
        header.text = SubagentText.header(agents)
        model.replaceAll(agents)
        val rowHeight = list.getCellBounds(0, 0)?.height ?: JBUI.scale(24)
        // More than fit: show half of the next row as well, so it is clear the list goes on.
        val visible = if (agents.size > VISIBLE_ROWS) VISIBLE_ROWS + 0.5 else agents.size.coerceAtLeast(1).toDouble()
        scroll.preferredSize = Dimension(width, (rowHeight * visible).toInt())
        component.isVisible = agents.isNotEmpty()
        val open = sideId?.let { id -> agents.indexOfFirst { it.id == id } } ?: -1
        if (sideId != null && open < 0) closeSide()
        if (open >= 0) {
            list.selectedIndex = open
            sideLabel?.text = SubagentText.detailsHtml(agents[open], Instant.now(), rows)
        } else {
            list.clearSelection()
        }
        if (wasVisible != component.isVisible || agents.isNotEmpty()) relayout()
        side?.let(::placeSide)
    }

    private fun openSide(agent: SubagentInfo, index: Int) {
        closeSide()
        val label = JBLabel(SubagentText.detailsHtml(agent, Instant.now(), rows)).apply {
            font = JBFont.label().biggerOn(1f)
            foreground = POPUP_FOREGROUND
            border = JBUI.Borders.empty(4, 12, 10, 12)
        }
        val p = JBPopupFactory.getInstance()
            .createComponentPopupBuilder(popupFrame(agent.name.take(TITLE_MAX), label, null, ::closeSide), null)
            .setRequestFocus(false)
            .setFocusable(false)
            // The IDE sends a click outside only to the topmost popup, so this one decides for both: a click in the
            // details popup (e.g. another agent) keeps it open; a click anywhere else closes both.
            .setCancelOnClickOutside(true)
            .setCancelCallback {
                if (closingOnPurpose) {
                    true
                } else if (clickInsideHost()) {
                    false
                } else {
                    SwingUtilities.invokeLater(closeHost)
                    true
                }
            }
            .setMovable(false)
            .setResizable(false)
            .createPopup()
        p.addListener(object : JBPopupListener {
            override fun onClosed(event: LightweightWindowEvent) {
                if (side === p) {
                    side = null
                    sideLabel = null
                    sideId = null
                    list.clearSelection()
                }
            }
        })
        side = p
        sideLabel = label
        sideId = agent.id
        list.selectedIndex = index
        p.show(RelativePoint.fromScreen(position(p.content.preferredSize)))
        placeSide(p)
    }

    /** Beside the details popup, bottom edges level, so neither covers the status bar. */
    private fun placeSide(p: JBPopup) {
        // pack() caps the height at the distance to the screen bottom from the current top; move first.
        p.setLocation(position(p.content.preferredSize))
        p.pack(true, true)
        p.setLocation(position(p.size))
    }

    private fun position(size: Dimension): Point {
        val window = SwingUtilities.getWindowAncestor(list) ?: return Point(0, 0)
        val bounds = Rectangle(window.locationOnScreen, window.size)
        return PopupPlacement.beside(bounds, size, ScreenUtil.getScreenRectangle(bounds.location), JBUI.scale(6))
    }

    private fun clickInsideHost(): Boolean {
        val c = (IdeEventQueue.getInstance().trueCurrentEvent as? MouseEvent)?.component ?: return false
        val host = SwingUtilities.getRoot(list) ?: return false
        return SwingUtilities.getRoot(c) === host
    }

    private fun closeSide() {
        val p = side ?: return
        side = null
        sideLabel = null
        sideId = null
        list.clearSelection()
        closingOnPurpose = true
        try {
            p.cancel()
        } finally {
            closingOnPurpose = false
        }
    }

    override fun owns(c: Component?): Boolean {
        c ?: return false
        if (SwingUtilities.isDescendingFrom(c, component)) return true
        val content = side?.content ?: return false
        return SwingUtilities.isDescendingFrom(c, content)
    }

    override fun dispose() {
        job.cancel()
        closeSide()
    }

    /** Robot icon + name, a spinner while running; rounded highlight on hover and for the open agent, as in menus. */
    private inner class Renderer : ListCellRenderer<SubagentInfo> {
        private val title = JBLabel().apply {
            icon = SUBAGENT_ICON
            iconTextGap = JBUI.scale(6)
            font = JBFont.label().biggerOn(1f)
        }
        private val spinner = JBLabel()
        private var fill: Color? = null
        private val cell = object : JPanel(BorderLayout()) {
            override fun paintComponent(g: Graphics) {
                val c = fill ?: return
                val g2 = g.create() as Graphics2D
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                    g2.color = c
                    val inset = JBUI.scale(6)
                    val arc = JBUI.scale(8)
                    g2.fillRoundRect(inset, 0, width - inset * 2, height, arc, arc)
                } finally {
                    g2.dispose()
                }
            }
        }.apply {
            isOpaque = false
            border = JBUI.Borders.empty(3, 12)
            add(title, BorderLayout.CENTER)
            add(spinner, BorderLayout.EAST)
        }

        override fun getListCellRendererComponent(
            list: JList<out SubagentInfo>,
            value: SubagentInfo?,
            index: Int,
            selected: Boolean,
            focused: Boolean,
        ): Component {
            title.text = value?.name ?: ""
            spinner.icon = if (value != null && SubagentText.running(value)) AnimatedIcon.Default.INSTANCE else null
            fill = when {
                selected -> JBUI.CurrentTheme.List.Selection.background(true)
                index == hovered -> JBUI.CurrentTheme.List.Hover.background(true)
                else -> null
            }
            title.foreground = if (selected) JBUI.CurrentTheme.List.Selection.foreground(true) else POPUP_FOREGROUND
            return cell
        }
    }

    /** A thin line like the separators in IDE popup menus. */
    private class Separator : JComponent() {
        init {
            border = JBUI.Borders.empty(2, 12, 8, 12)
        }

        override fun getPreferredSize(): Dimension {
            val i = insets
            return Dimension(i.left + i.right, i.top + i.bottom + JBUI.scale(1))
        }

        override fun paintComponent(g: Graphics) {
            val i = insets
            g.color = SEPARATOR_COLOR
            g.fillRect(i.left, i.top, width - i.left - i.right, JBUI.scale(1))
        }
    }

    private companion object {
        const val VISIBLE_ROWS = 8
        const val MIN_WIDTH = 320
        const val TITLE_MAX = 60
    }
}
