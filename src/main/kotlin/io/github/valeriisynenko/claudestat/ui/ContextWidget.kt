package io.github.valeriisynenko.claudestat.ui

import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.CustomStatusBarWidget
import com.intellij.openapi.wm.StatusBar
import com.intellij.openapi.wm.StatusBarWidget
import com.intellij.openapi.wm.StatusBarWidgetFactory
import io.github.valeriisynenko.claudestat.ClaudeStatBundle
import io.github.valeriisynenko.claudestat.bridge.BridgeInstaller
import io.github.valeriisynenko.claudestat.bridge.SettingsJsonPatcher
import io.github.valeriisynenko.claudestat.data.ClaudePaths
import kotlinx.coroutines.Job
import java.awt.Cursor
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.util.concurrent.atomic.AtomicBoolean
import javax.swing.JComponent

const val CONTEXT_WIDGET_ID = "ClaudeStat.Context"

class ContextWidget(private val project: Project) : CustomStatusBarWidget {
    private val component = SegmentsComponent()
    private var job: Job? = null
    private var view: ContextView? = null
    private val connecting = AtomicBoolean(false)

    override fun ID(): String = CONTEXT_WIDGET_ID

    override fun getComponent(): JComponent = component

    override fun install(statusBar: StatusBar) {
        component.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                if (view?.notConnected == true) connect()
            }
        })
        val tracker = ProjectSessionTracker.getInstance(project)
        job = tracker.collectOnEdt(tracker.context, ::render)
    }

    private fun render(v: ContextView) {
        view = v
        val label = ClaudeStatBundle.message("widget.context.label")
        val segments = ArrayList<Segment>()
        if (v.notConnected || v.percent == null) {
            segments += Segment.Text(v.text)
        } else {
            segments += Segment.Text(label)
            segments += Segment.Bar(v.percent, WidgetColors.bar(v.severity))
            segments += Segment.Text(v.text.removePrefix(label).trim(), WidgetColors.text(v.severity))
        }
        if (v.warnOthers) segments += Segment.Text(ClaudeStatBundle.message("widget.context.warnOthers"), WidgetColors.WARNING)
        component.cursor = if (v.notConnected) Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) else Cursor.getDefaultCursor()
        component.update(segments, v.stale, v.tooltipHtml)
    }

    private fun connect() {
        if (!connecting.compareAndSet(false, true)) return
        ApplicationManager.getApplication().executeOnPooledThread {
            try {
                BridgeInstaller(ClaudePaths()).connect()
                notify("onboarding.connected", NotificationType.INFORMATION)
            } catch (_: SettingsJsonPatcher.InvalidSettings) {
                notify("onboarding.invalid", NotificationType.ERROR)
            } catch (e: Exception) {
                LOG.warn("Connect failed", e)
                notify("onboarding.failed", NotificationType.ERROR)
            } finally {
                connecting.set(false)
                if (!project.isDisposed) ProjectSessionTracker.getInstance(project).refresh()
            }
        }
    }

    private fun notify(bodyKey: String, type: NotificationType) {
        if (project.isDisposed) return
        NotificationGroupManager.getInstance().getNotificationGroup("ClaudeStat")
            .createNotification(ClaudeStatBundle.message("notification.title"), ClaudeStatBundle.message(bodyKey), type)
            .notify(project)
    }

    override fun dispose() {
        job?.cancel()
        job = null
    }

    companion object {
        private val LOG = logger<ContextWidget>()
    }
}

class ContextWidgetFactory : StatusBarWidgetFactory {
    override fun getId(): String = CONTEXT_WIDGET_ID
    override fun getDisplayName(): String = ClaudeStatBundle.message("widget.context.name")
    override fun isAvailable(project: Project): Boolean = true
    override fun createWidget(project: Project): StatusBarWidget = ContextWidget(project)
    override fun canBeEnabledOn(statusBar: StatusBar): Boolean = true
}
