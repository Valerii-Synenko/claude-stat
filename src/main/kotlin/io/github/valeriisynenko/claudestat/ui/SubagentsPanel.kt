package io.github.valeriisynenko.claudestat.ui

import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.popup.JBPopup
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.ui.popup.JBPopupListener
import com.intellij.openapi.ui.popup.LightweightWindowEvent
import com.intellij.ui.AnimatedIcon
import com.intellij.ui.CollectionListModel
import com.intellij.ui.ScreenUtil
import com.intellij.ui.SimpleListCellRenderer
import com.intellij.ui.awt.RelativePoint
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.JBFont
import com.intellij.util.ui.JBUI
import io.github.valeriisynenko.claudestat.data.SubagentInfo
import kotlinx.coroutines.Job
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Dimension
import java.awt.Point
import java.awt.Rectangle
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.nio.file.Path
import java.time.Instant
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.ListSelectionModel
import javax.swing.ScrollPaneConstants
import javax.swing.SwingUtilities

/**
 * The Subagents section of the Context Window popup: a header, a scrollable list of agent names and, on click, a side
 * popup with that agent's details. Watches the session's `subagents/` directory only while it exists (popup open).
 */
internal class SubagentsPanel(
    project: Project,
    dir: Path,
    agentDirs: List<Path>,
    private val width: Int,
    private val relayout: () -> Unit,
) : PopupExtra {
    private val header = JBLabel().apply {
        font = JBFont.label().biggerOn(1f).asBold()
        foreground = POPUP_FOREGROUND
        border = JBUI.Borders.empty(0, 12, 4, 12)
    }
    private val model = CollectionListModel<SubagentInfo>()
    private val list = object : JBList<SubagentInfo>(model) {
        override fun getToolTipText(e: MouseEvent): String? =
            locationToIndex(e.point).takeIf { it >= 0 && getCellBounds(it, it).contains(e.point) }?.let { model.getElementAt(it).name }

        override fun getScrollableTracksViewportWidth() = true
    }.apply {
        selectionMode = ListSelectionModel.SINGLE_SELECTION
        visibleRowCount = VISIBLE_ROWS
        isOpaque = false
        putClientProperty(AnimatedIcon.ANIMATION_IN_RENDERER_ALLOWED, true)
        cellRenderer = SimpleListCellRenderer.create { label, value: SubagentInfo?, _ ->
            label.text = value?.name ?: ""
            label.icon = if (value != null && SubagentText.running(value)) AnimatedIcon.Default.INSTANCE else null
            label.horizontalTextPosition = JBLabel.LEFT
            label.font = JBFont.label().biggerOn(1f)
        }
    }
    private val scroll = JBScrollPane(list).apply {
        horizontalScrollBarPolicy = ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER
        border = JBUI.Borders.empty()
        isOpaque = false
        viewport.isOpaque = false
    }
    override val component: JComponent = JPanel(BorderLayout()).apply {
        isOpaque = false
        border = JBUI.Borders.emptyBottom(8)
        add(header, BorderLayout.NORTH)
        add(scroll, BorderLayout.CENTER)
        isVisible = false
    }

    private var side: JBPopup? = null
    private var sideLabel: JBLabel? = null
    private var sideId: String? = null
    private val job: Job = ProjectSessionTracker.getInstance(project).collectOnEdt(
        ProjectSessionTracker.getInstance(project).subagents(dir, agentDirs),
        ::render,
    )

    init {
        list.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                val i = list.locationToIndex(e.point)
                if (i < 0 || !list.getCellBounds(i, i).contains(e.point)) return
                val agent = model.getElementAt(i)
                if (agent.id == sideId) closeSide() else openSide(agent, i)
            }
        })
    }

    private fun render(agents: List<SubagentInfo>) {
        val wasVisible = component.isVisible
        header.text = SubagentText.header(agents)
        model.replaceAll(agents)
        val rows = agents.size.coerceIn(1, VISIBLE_ROWS)
        scroll.preferredSize = Dimension(width, list.getCellBounds(0, 0)?.height?.times(rows) ?: JBUI.scale(22) * rows)
        component.isVisible = agents.isNotEmpty()
        val open = sideId?.let { id -> agents.indexOfFirst { it.id == id } } ?: -1
        if (sideId != null && open < 0) closeSide()
        if (open >= 0) {
            list.selectedIndex = open
            sideLabel?.text = SubagentText.detailsHtml(agents[open], Instant.now())
            side?.let { placeSide(it, open) }
        } else {
            list.clearSelection()
        }
        if (wasVisible != component.isVisible || agents.isNotEmpty()) relayout()
    }

    private fun openSide(agent: SubagentInfo, index: Int) {
        closeSide()
        val label = JBLabel(SubagentText.detailsHtml(agent, Instant.now())).apply {
            font = JBFont.label().biggerOn(1f)
            foreground = POPUP_FOREGROUND
            border = JBUI.Borders.empty(4, 12, 10, 12)
        }
        val p = JBPopupFactory.getInstance()
            .createComponentPopupBuilder(popupFrame(agent.name.take(TITLE_MAX), label, null, ::closeSide), null)
            .setRequestFocus(false)
            .setFocusable(false)
            .setCancelOnClickOutside(false)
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
        p.show(RelativePoint.fromScreen(position(p.content.preferredSize, index)))
        placeSide(p, index)
    }

    /** Right of the details popup (left when it would leave the screen), top edge level with the clicked row. */
    private fun placeSide(p: JBPopup, index: Int) {
        p.pack(true, true)
        p.setLocation(position(p.size, index))
    }

    private fun position(size: Dimension, index: Int): Point {
        val window = SwingUtilities.getWindowAncestor(list) ?: return Point(0, 0)
        val row = list.getCellBounds(index, index)?.location ?: Point(0, 0)
        SwingUtilities.convertPointToScreen(row, list)
        val bounds = Rectangle(window.locationOnScreen, window.size).apply { y = row.y }
        return PopupPlacement.beside(bounds, size, ScreenUtil.getScreenRectangle(row), JBUI.scale(6))
    }

    private fun closeSide() {
        val p = side ?: return
        side = null
        sideLabel = null
        sideId = null
        list.clearSelection()
        p.cancel()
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

    private companion object {
        const val VISIBLE_ROWS = 8
        const val TITLE_MAX = 60
    }
}
