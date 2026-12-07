package io.github.valeriisynenko.claudestat.settings

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.options.Configurable
import com.intellij.openapi.options.ConfigurationException
import com.intellij.openapi.ui.DialogPanel
import com.intellij.openapi.ui.Messages
import com.intellij.ui.dsl.builder.COLUMNS_SHORT
import com.intellij.ui.dsl.builder.bindIntText
import com.intellij.ui.dsl.builder.columns
import com.intellij.ui.dsl.builder.panel
import com.intellij.ui.components.JBLabel
import io.github.valeriisynenko.claudestat.ClaudeStatBundle
import io.github.valeriisynenko.claudestat.bridge.BridgeInstaller
import io.github.valeriisynenko.claudestat.bridge.BridgeStatus
import io.github.valeriisynenko.claudestat.bridge.SettingsJsonPatcher
import io.github.valeriisynenko.claudestat.data.ClaudePaths
import io.github.valeriisynenko.claudestat.ui.ProjectSessionTracker
import javax.swing.JButton

class ClaudeStatConfigurable(private val paths: ClaudePaths = ClaudePaths()) : Configurable {
    private var ctxWarn = 0
    private var ctxCritical = 0
    private var limWarn = 0
    private var limCritical = 0
    private var panel: DialogPanel? = null
    private val statusLabel = JBLabel()
    private val actionButton = JButton()
    private val keepButton = JButton(ClaudeStatBundle.message("settings.keepMine"))
    private var status: BridgeStatus = BridgeStatus.NOT_CONNECTED

    override fun getDisplayName(): String = ClaudeStatBundle.message("settings.title")

    private fun loadFromSettings() {
        val s = ClaudeStatSettings.getInstance().state
        ctxWarn = s.ctxWarn
        ctxCritical = s.ctxCritical
        limWarn = s.limWarn
        limCritical = s.limCritical
    }

    override fun createComponent() = run {
        loadFromSettings()
        status = readStatus()
        updateStatusUi()
        actionButton.addActionListener { runBridgeOp(disconnect = status == BridgeStatus.CONNECTED) }
        keepButton.addActionListener { runBridgeOp(disconnect = true) }
        panel {
            group(ClaudeStatBundle.message("settings.group.context")) {
                thresholdRow(::ctxWarn, ::ctxCritical)
            }
            group(ClaudeStatBundle.message("settings.group.limits")) {
                thresholdRow(::limWarn, ::limCritical)
            }
            group(ClaudeStatBundle.message("settings.group.bridge")) {
                row {
                    cell(statusLabel)
                    cell(actionButton)
                    cell(keepButton)
                }
            }
        }.also { panel = it }
    }

    private fun com.intellij.ui.dsl.builder.Panel.thresholdRow(
        warn: kotlin.reflect.KMutableProperty0<Int>,
        critical: kotlin.reflect.KMutableProperty0<Int>,
    ) {
        row(ClaudeStatBundle.message("settings.warn")) {
            intTextField(1..100).columns(COLUMNS_SHORT).bindIntText(warn)
        }
        row(ClaudeStatBundle.message("settings.critical")) {
            intTextField(1..100).columns(COLUMNS_SHORT).bindIntText(critical)
        }
    }

    override fun isModified(): Boolean {
        panel?.apply()
        val s = ClaudeStatSettings.getInstance().state
        return ctxWarn != s.ctxWarn || ctxCritical != s.ctxCritical || limWarn != s.limWarn || limCritical != s.limCritical
    }

    @Throws(ConfigurationException::class)
    override fun apply() {
        panel?.apply()
        for (v in listOf(ctxWarn, ctxCritical, limWarn, limCritical)) {
            if (v !in 1..100) throw ConfigurationException(ClaudeStatBundle.message("settings.error.range"))
        }
        if (ctxWarn >= ctxCritical || limWarn >= limCritical) {
            throw ConfigurationException(ClaudeStatBundle.message("settings.error.order"))
        }
        val s = ClaudeStatSettings.getInstance().state
        s.ctxWarn = ctxWarn
        s.ctxCritical = ctxCritical
        s.limWarn = limWarn
        s.limCritical = limCritical
        ProjectSessionTracker.refreshAll()
    }

    override fun reset() {
        loadFromSettings()
        panel?.reset()
    }

    override fun disposeUIResources() {
        panel = null
    }

    /** Test hook: sets the local copy and syncs the UI from it. */
    internal fun setThresholds(ctxWarn: Int, ctxCritical: Int, limWarn: Int, limCritical: Int) {
        this.ctxWarn = ctxWarn
        this.ctxCritical = ctxCritical
        this.limWarn = limWarn
        this.limCritical = limCritical
        panel?.reset()
    }

    private fun readStatus(): BridgeStatus = try {
        BridgeInstaller(paths).status()
    } catch (e: Exception) {
        LOG.debug("Bridge status unavailable", e)
        BridgeStatus.NOT_CONNECTED
    }

    private fun updateStatusUi() {
        val (labelKey, buttonKey) = when (status) {
            BridgeStatus.CONNECTED -> "settings.status.connected" to "settings.disconnect"
            BridgeStatus.NOT_CONNECTED -> "settings.status.notConnected" to "settings.connect"
            BridgeStatus.REPLACED_EXTERNALLY -> "settings.status.replaced" to "settings.connect"
        }
        statusLabel.text = ClaudeStatBundle.message(labelKey)
        actionButton.text = ClaudeStatBundle.message(buttonKey)
        actionButton.isEnabled = true
        // "Keep my statusLine": accept the user's replacement and forget our saved original.
        keepButton.isVisible = status == BridgeStatus.REPLACED_EXTERNALLY
        keepButton.isEnabled = true
    }

    internal fun keepButtonVisible(): Boolean = keepButton.isVisible

    private fun runBridgeOp(disconnect: Boolean) {
        actionButton.isEnabled = false
        keepButton.isEnabled = false
        ApplicationManager.getApplication().executeOnPooledThread {
            var error: String? = null
            try {
                val installer = BridgeInstaller(paths)
                if (disconnect) installer.disconnect() else installer.connect()
            } catch (_: SettingsJsonPatcher.InvalidSettings) {
                error = ClaudeStatBundle.message("onboarding.invalid")
            } catch (e: Exception) {
                LOG.warn("Bridge toggle failed", e)
                error = ClaudeStatBundle.message("onboarding.failed")
            }
            val newStatus = readStatus()
            ApplicationManager.getApplication().invokeLater({
                status = newStatus
                updateStatusUi()
                if (error != null) {
                    Messages.showErrorDialog(error, ClaudeStatBundle.message("notification.title"))
                } else {
                    ProjectSessionTracker.refreshAll()
                }
            }, ModalityState.any())
        }
    }

    companion object {
        private val LOG = logger<ClaudeStatConfigurable>()
    }
}
