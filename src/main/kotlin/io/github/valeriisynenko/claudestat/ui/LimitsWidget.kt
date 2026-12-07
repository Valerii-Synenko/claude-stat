package io.github.valeriisynenko.claudestat.ui

import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.CustomStatusBarWidget
import com.intellij.openapi.wm.StatusBar
import com.intellij.openapi.wm.StatusBarWidget
import com.intellij.openapi.wm.StatusBarWidgetFactory
import io.github.valeriisynenko.claudestat.ClaudeStatBundle
import kotlinx.coroutines.Job
import javax.swing.JComponent

const val LIMITS_WIDGET_ID = "ClaudeStat.Limits"

class LimitsWidget(private val project: Project) : CustomStatusBarWidget {
    private val component = SegmentsComponent()
    private var job: Job? = null

    override fun ID(): String = LIMITS_WIDGET_ID

    override fun getComponent(): JComponent = component

    override fun install(statusBar: StatusBar) {
        val tracker = ProjectSessionTracker.getInstance(project)
        job = tracker.collectOnEdt(tracker.limits, ::render)
    }

    private fun render(v: LimitsView) {
        val segments = ArrayList<Segment>()
        if (v.parts.isEmpty()) {
            segments += Segment.Text(ClaudeStatBundle.message("widget.limits.none"))
        } else {
            v.parts.forEachIndexed { i, (text, sev) ->
                if (i > 0) segments += Segment.Text("·")
                segments += Segment.Text(text, WidgetColors.text(sev))
            }
        }
        component.update(segments, v.stale, v.tooltipHtml)
    }

    override fun dispose() {
        job?.cancel()
        job = null
    }
}

class LimitsWidgetFactory : StatusBarWidgetFactory {
    override fun getId(): String = LIMITS_WIDGET_ID
    override fun getDisplayName(): String = ClaudeStatBundle.message("widget.limits.name")
    override fun isAvailable(project: Project): Boolean = true
    override fun createWidget(project: Project): StatusBarWidget = LimitsWidget(project)
    override fun canBeEnabledOn(statusBar: StatusBar): Boolean = true
}
