package io.github.valeriisynenko.claudestat.bridge

import com.intellij.notification.Notification
import com.intellij.notification.NotificationAction
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.ProjectActivity
import io.github.valeriisynenko.claudestat.ClaudeStatBundle
import io.github.valeriisynenko.claudestat.data.ClaudePaths
import io.github.valeriisynenko.claudestat.settings.ClaudeStatSettings
import io.github.valeriisynenko.claudestat.ui.ProjectSessionTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

class OnboardingActivity : ProjectActivity {
    override suspend fun execute(project: Project) {
        val settings = ClaudeStatSettings.getInstance()
        val status = try {
            withContext(Dispatchers.IO) { BridgeInstaller(ClaudePaths()).status() }
        } catch (e: Exception) {
            LOG.warn("Could not determine bridge status", e)
            return
        }
        when (status) {
            BridgeStatus.CONNECTED -> {
                try {
                    withContext(Dispatchers.IO) { BridgeInstaller(ClaudePaths()).refreshScripts() }
                } catch (e: Exception) {
                    LOG.warn("Could not refresh the bridge script", e)
                }
            }
            BridgeStatus.NOT_CONNECTED -> {
                if (settings.state.onboardingDismissed) return
                if (!shown.compareAndSet(false, true)) return
                notify("onboarding.connect.body", NotificationType.INFORMATION, project) { n ->
                    n.addAction(connectAction("onboarding.connect.action", project))
                    n.addAction(NotificationAction.createSimpleExpiring(
                        ClaudeStatBundle.message("onboarding.dismiss.action"),
                    ) { settings.state.onboardingDismissed = true })
                }
            }
            BridgeStatus.REPLACED_EXTERNALLY -> {
                if (!shown.compareAndSet(false, true)) return
                notify("onboarding.reconnect.body", NotificationType.WARNING, project) { n ->
                    n.addAction(connectAction("onboarding.reconnect.action", project))
                    n.addAction(keepMineAction(project))
                }
            }
        }
    }

    private fun connectAction(key: String, project: Project) =
        NotificationAction.createSimpleExpiring(ClaudeStatBundle.message(key)) {
            ApplicationManager.getApplication().executeOnPooledThread {
                try {
                    BridgeInstaller(ClaudePaths()).connect()
                    ProjectSessionTracker.refreshAll()
                    notify("onboarding.connected", NotificationType.INFORMATION, project)
                } catch (_: SettingsJsonPatcher.InvalidSettings) {
                    notify("onboarding.invalid", NotificationType.ERROR, project)
                } catch (e: Exception) {
                    LOG.warn("Connect failed", e)
                    notify("onboarding.failed", NotificationType.ERROR, project)
                }
            }
        }

    /** Accepts the user's own statusLine: disconnect() leaves it untouched and deletes our saved original. */
    private fun keepMineAction(project: Project) =
        NotificationAction.createSimpleExpiring(ClaudeStatBundle.message("onboarding.keepMine.action")) {
            ApplicationManager.getApplication().executeOnPooledThread {
                try {
                    BridgeInstaller(ClaudePaths()).disconnect()
                    ProjectSessionTracker.refreshAll()
                } catch (_: SettingsJsonPatcher.InvalidSettings) {
                    notify("onboarding.invalid", NotificationType.ERROR, project)
                } catch (e: Exception) {
                    LOG.warn("Disconnect failed", e)
                    notify("onboarding.keepMine.failed", NotificationType.ERROR, project)
                }
            }
        }

    private fun notify(
        bodyKey: String,
        type: NotificationType,
        project: Project,
        configure: (Notification) -> Unit = {},
    ) {
        val n = NotificationGroupManager.getInstance().getNotificationGroup("ClaudeStat")
            .createNotification(ClaudeStatBundle.message("notification.title"), ClaudeStatBundle.message(bodyKey), type)
        configure(n)
        n.notify(project)
    }

    companion object {
        private val LOG = logger<OnboardingActivity>()
        private val shown = AtomicBoolean(false)
    }
}
