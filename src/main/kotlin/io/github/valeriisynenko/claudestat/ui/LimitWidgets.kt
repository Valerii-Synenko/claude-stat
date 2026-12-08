package io.github.valeriisynenko.claudestat.ui

import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.CustomStatusBarWidget
import com.intellij.openapi.wm.StatusBar
import com.intellij.openapi.wm.StatusBarWidget
import com.intellij.openapi.wm.StatusBarWidgetFactory
import io.github.valeriisynenko.claudestat.ClaudeStatBundle
import io.github.valeriisynenko.claudestat.settings.ClaudeStatSettings
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import java.awt.Cursor
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.JComponent

const val FIVE_HOUR_WIDGET_ID = "ClaudeStat.FiveHour"
const val SEVEN_DAY_WIDGET_ID = "ClaudeStat.SevenDay"

/** One usage-limit indicator (5h or 7d) with its own bar. */
class LimitWidget(
    private val project: Project,
    private val id: String,
    private val flow: (ProjectSessionTracker) -> StateFlow<IndicatorView>,
) : CustomStatusBarWidget {
    private val component = SegmentsComponent()
    private var job: Job? = null

    override fun ID(): String = id

    override fun getComponent(): JComponent = component

    override fun install(statusBar: StatusBar) {
        component.cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        component.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) = component.togglePopup()
        })
        val tracker = ProjectSessionTracker.getInstance(project)
        job = tracker.collectOnEdt(flow(tracker)) { component.update(segmentsOf(it), it.stale, it.tooltipHtml, it.title) }
    }

    override fun dispose() {
        component.closePopup()
        job?.cancel()
        job = null
    }
}

class FiveHourWidgetFactory : StatusBarWidgetFactory {
    override fun getId(): String = FIVE_HOUR_WIDGET_ID
    override fun getDisplayName(): String = ClaudeStatBundle.message("widget.fiveHour.name")
    override fun isAvailable(project: Project): Boolean = ClaudeStatSettings.getInstance().isWidgetVisible(FIVE_HOUR_WIDGET_ID)
    override fun createWidget(project: Project): StatusBarWidget = LimitWidget(project, FIVE_HOUR_WIDGET_ID) { it.fiveHour }
    override fun canBeEnabledOn(statusBar: StatusBar): Boolean = true
}

class SevenDayWidgetFactory : StatusBarWidgetFactory {
    override fun getId(): String = SEVEN_DAY_WIDGET_ID
    override fun getDisplayName(): String = ClaudeStatBundle.message("widget.sevenDay.name")
    override fun isAvailable(project: Project): Boolean = ClaudeStatSettings.getInstance().isWidgetVisible(SEVEN_DAY_WIDGET_ID)
    override fun createWidget(project: Project): StatusBarWidget = LimitWidget(project, SEVEN_DAY_WIDGET_ID) { it.sevenDay }
    override fun canBeEnabledOn(statusBar: StatusBar): Boolean = true
}
