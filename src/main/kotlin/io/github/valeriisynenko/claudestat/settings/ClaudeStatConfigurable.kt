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
import com.intellij.ui.dsl.builder.bind
import com.intellij.ui.dsl.builder.bindSelected
import com.intellij.openapi.components.service
import com.intellij.openapi.project.ProjectManager
import com.intellij.openapi.wm.StatusBarWidgetFactory
import com.intellij.openapi.wm.impl.status.widget.StatusBarWidgetsManager
import io.github.valeriisynenko.claudestat.ui.BarDisplay
import io.github.valeriisynenko.claudestat.ui.BarStyle
import io.github.valeriisynenko.claudestat.ui.CONTEXT_WIDGET_ID
import io.github.valeriisynenko.claudestat.ui.FIVE_HOUR_WIDGET_ID
import io.github.valeriisynenko.claudestat.ui.SEVEN_DAY_WIDGET_ID
import io.github.valeriisynenko.claudestat.ui.ContextRows
import io.github.valeriisynenko.claudestat.ui.SubagentRows
import com.intellij.ui.dsl.builder.columns
import com.intellij.ui.dsl.builder.Panel
import com.intellij.ui.dsl.builder.panel
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.dsl.builder.selected
import com.intellij.ui.dsl.builder.Cell
import javax.swing.Icon
import java.awt.Component
import java.awt.Graphics
import com.intellij.ui.components.JBLabel
import io.github.valeriisynenko.claudestat.ClaudeStatBundle
import io.github.valeriisynenko.claudestat.bridge.BridgeInstaller
import io.github.valeriisynenko.claudestat.bridge.BridgeStatus
import io.github.valeriisynenko.claudestat.bridge.SettingsJsonPatcher
import io.github.valeriisynenko.claudestat.data.ClaudePaths
import io.github.valeriisynenko.claudestat.logic.ColorStops
import io.github.valeriisynenko.claudestat.ui.WidgetColors
import io.github.valeriisynenko.claudestat.ui.ProjectSessionTracker
import javax.swing.JButton

class ClaudeStatConfigurable(private val paths: ClaudePaths = ClaudePaths()) : Configurable {
    private var showCtxWidget = true
    private var showFiveHourWidget = true
    private var showSevenDayWidget = true
    private var showBar = true
    private var showPercent = true
    private var barStyle = BarStyle.LINE
    private var rowFull = true
    private var rowTokens = true
    private var rowModel = true
    private var rowCost = true
    private var rowSubagents = true
    private var subModel = true
    private var subTokens = true
    private var subCost = true
    private var subTime = true
    private var subType = true
    private var subRights = true
    private var subUsed = true
    private var subStatus = true
    private var ctxYellow = 0
    private var ctxOrange = 0
    private var ctxRed = 0
    private var limYellow = 0
    private var limOrange = 0
    private var limRed = 0
    /** The six stop fields in order ctx yellow/orange/red, limits yellow/orange/red. */
    private val stopFields = ArrayList<javax.swing.JTextField>()
    private fun typed(i: Int, fallback: Int) = stopFields.getOrNull(i)?.text?.trim()?.toIntOrNull() ?: fallback
    private val ctxPreview = GradientPreview { ColorStops(typed(0, ctxYellow), typed(1, ctxOrange), typed(2, ctxRed)) }
    private val limPreview = GradientPreview { ColorStops(typed(3, limYellow), typed(4, limOrange), typed(5, limRed)) }
    private var panel: DialogPanel? = null
    private val statusLabel = JBLabel()
    private val actionButton = JButton()
    private val keepButton = JButton(ClaudeStatBundle.message("settings.keepMine"))
    private var status: BridgeStatus = BridgeStatus.NOT_CONNECTED

    override fun getDisplayName(): String = ClaudeStatBundle.message("settings.title")

    private fun loadFromSettings() {
        val s = ClaudeStatSettings.getInstance().state
        ctxYellow = s.ctxYellow
        ctxOrange = s.ctxOrange
        ctxRed = s.ctxRed
        limYellow = s.limYellow
        limOrange = s.limOrange
        limRed = s.limRed
        val st = ClaudeStatSettings.getInstance()
        setLocalDisplay(st.barDisplay)
        setLocalRows(st.contextRows)
        setLocalSubagentRows(st.subagentRows)
        showCtxWidget = widgetEnabled(CONTEXT_WIDGET_ID)
        showFiveHourWidget = widgetEnabled(FIVE_HOUR_WIDGET_ID)
        showSevenDayWidget = widgetEnabled(SEVEN_DAY_WIDGET_ID)
    }

    private fun widgetEnabled(id: String) = ClaudeStatSettings.getInstance().isWidgetVisible(id)

    /** Stores visibility and asks every open project's status bar to re-check the widget's availability. */
    private fun setWidgetEnabled(id: String, enabled: Boolean) {
        if (widgetEnabled(id) == enabled) return
        ClaudeStatSettings.getInstance().setWidgetVisible(id, enabled)
        val factory = StatusBarWidgetFactory.EP_NAME.extensionList.firstOrNull { it.id == id } ?: return
        for (project in ProjectManager.getInstance().openProjects) {
            if (!project.isDisposed) project.service<StatusBarWidgetsManager>().updateWidget(factory)
        }
    }

    private fun localWidgets() = Triple(showCtxWidget, showFiveHourWidget, showSevenDayWidget)
    private fun savedWidgets() = Triple(widgetEnabled(CONTEXT_WIDGET_ID), widgetEnabled(FIVE_HOUR_WIDGET_ID), widgetEnabled(SEVEN_DAY_WIDGET_ID))

    private fun setLocalDisplay(d: BarDisplay) {
        showBar = d.bar; showPercent = d.percent; barStyle = d.style
    }

    private fun setLocalRows(r: ContextRows) {
        rowFull = r.full; rowTokens = r.tokens
        rowModel = r.model; rowCost = r.cost; rowSubagents = r.subagents
    }

    private fun localDisplay() = BarDisplay(showBar, showPercent, barStyle)
    private fun localRows() = ContextRows(rowFull, rowTokens, rowModel, rowCost, rowSubagents)

    private fun setLocalSubagentRows(r: SubagentRows) {
        subModel = r.model; subTokens = r.tokens; subCost = r.cost; subTime = r.time
        subType = r.type; subRights = r.rights; subUsed = r.used; subStatus = r.status
    }

    private fun localSubagentRows() = SubagentRows(subModel, subTokens, subCost, subTime, subType, subRights, subUsed, subStatus)

    private fun local() = ColorStops(ctxYellow, ctxOrange, ctxRed) to ColorStops(limYellow, limOrange, limRed)

    override fun createComponent() = run {
        stopFields.clear()
        loadFromSettings()
        status = readStatus()
        updateStatusUi()
        actionButton.addActionListener { runBridgeOp(disconnect = status == BridgeStatus.CONNECTED) }
        keepButton.addActionListener { runBridgeOp(disconnect = true) }
        panel {
            group(ClaudeStatBundle.message("settings.group.context")) {
                row { comment(ClaudeStatBundle.message("settings.hint.context")) }
                stopRows(::ctxYellow, ::ctxOrange, ::ctxRed, ctxPreview)
            }
            group(ClaudeStatBundle.message("settings.group.limits")) {
                row { comment(ClaudeStatBundle.message("settings.hint.limits")) }
                stopRows(::limYellow, ::limOrange, ::limRed, limPreview)
            }
            group(ClaudeStatBundle.message("settings.group.statusBar")) {
                row { checkBox(ClaudeStatBundle.message("settings.widget.context")).bindSelected(::showCtxWidget) }
                row { checkBox(ClaudeStatBundle.message("settings.widget.fiveHour")).bindSelected(::showFiveHourWidget) }
                row { checkBox(ClaudeStatBundle.message("settings.widget.sevenDay")).bindSelected(::showSevenDayWidget) }
                lateinit var bar: Cell<JBCheckBox>
                row { bar = checkBox(ClaudeStatBundle.message("settings.showBar")).bindSelected(::showBar) }
                // Radio buttons, not segmentedButton: its bind() overloads differ between 253 and 262 (NoSuchMethodError).
                indent {
                    buttonsGroup {
                        row {
                            for (style in BarStyle.entries) {
                                radioButton(ClaudeStatBundle.message("settings.barStyle." + style.name.lowercase()), style)
                            }
                        }.enabledIf(bar.selected)
                    }.bind(::barStyle)
                }
                row { checkBox(ClaudeStatBundle.message("settings.showPercent")).bindSelected(::showPercent) }
            }
            group(ClaudeStatBundle.message("settings.group.contextDetails")) {
                row { checkBox(ClaudeStatBundle.message("tooltip.full")).bindSelected(::rowFull) }
                row { checkBox(ClaudeStatBundle.message("tooltip.tokens")).bindSelected(::rowTokens) }
                row { checkBox(ClaudeStatBundle.message("tooltip.model")).bindSelected(::rowModel) }
                row { checkBox(ClaudeStatBundle.message("tooltip.cost")).bindSelected(::rowCost) }
            }
            group(ClaudeStatBundle.message("settings.group.subagents")) {
                lateinit var show: Cell<JBCheckBox>
                row { show = checkBox(ClaudeStatBundle.message("settings.subagents.show")).bindSelected(::rowSubagents) }
                indent {
                    row { comment(ClaudeStatBundle.message("settings.hint.subagents")) }
                    for ((key, prop) in listOf(
                        "tooltip.model" to ::subModel, "tooltip.tokens" to ::subTokens, "tooltip.cost" to ::subCost,
                        "subagent.time" to ::subTime, "subagent.type" to ::subType, "subagent.rights" to ::subRights,
                        "subagent.used" to ::subUsed, "subagent.status" to ::subStatus,
                    )) {
                        row { checkBox(ClaudeStatBundle.message(key)).bindSelected(prop) }.enabledIf(show.selected)
                    }
                }
            }
            group(ClaudeStatBundle.message("settings.group.bridge")) {
                row {
                    cell(statusLabel)
                }
                row {
                    cell(actionButton)
                    cell(keepButton)
                }
                row { comment(ClaudeStatBundle.message("settings.hint.hide")) }
            }
        }.also { panel = it }
    }

    private fun Panel.stopRows(
        yellow: kotlin.reflect.KMutableProperty0<Int>,
        orange: kotlin.reflect.KMutableProperty0<Int>,
        red: kotlin.reflect.KMutableProperty0<Int>,
        preview: GradientPreview,
    ) {
        for ((key, prop, position) in listOf(
            Triple("settings.yellowFrom", yellow, 1.0),
            Triple("settings.orangeFrom", orange, 2.0),
            Triple("settings.redFrom", red, 3.0),
        )) {
            row(ClaudeStatBundle.message(key)) {
                icon(DotIcon(position))
                val field = intTextField(1..100).columns(COLUMNS_SHORT).bindIntText(prop)
                    .onChanged { preview.repaint() }
                stopFields += field.component
                label("%")
            }
        }
        row(ClaudeStatBundle.message("settings.preview")) { cell(preview) }
    }

    /** A small filled circle in the palette colour, used as a legend next to each stop. */
    private class DotIcon(private val position: Double) : Icon {
        override fun getIconWidth() = 10
        override fun getIconHeight() = 10
        override fun paintIcon(c: Component?, g: Graphics, x: Int, y: Int) {
            val g2 = g.create() as java.awt.Graphics2D
            try {
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
                g2.color = WidgetColors.at(position)
                g2.fillOval(x, y, 10, 10)
            } finally {
                g2.dispose()
            }
        }
    }

    override fun isModified(): Boolean {
        if (stopFields.any { it.text.trim().toIntOrNull() == null }) return true
        panel?.apply()
        val s = ClaudeStatSettings.getInstance()
        val (ctx, lim) = local()
        return ctx != s.contextStops || lim != s.limitStops || localDisplay() != s.barDisplay || localRows() != s.contextRows || localSubagentRows() != s.subagentRows ||
            localWidgets() != savedWidgets()
    }

    @Throws(ConfigurationException::class)
    override fun apply() {
        // An empty or non-numeric field would otherwise keep its last value silently.
        if (stopFields.any { it.text.trim().toIntOrNull() == null }) {
            throw ConfigurationException(ClaudeStatBundle.message("settings.error.range"))
        }
        panel?.apply()
        val (ctx, lim) = local()
        for (stops in listOf(ctx, lim)) {
            if (listOf(stops.yellow, stops.orange, stops.red).any { it !in 1..100 }) {
                throw ConfigurationException(ClaudeStatBundle.message("settings.error.range"))
            }
            if (!(stops.yellow < stops.orange && stops.orange < stops.red)) {
                throw ConfigurationException(ClaudeStatBundle.message("settings.error.order"))
            }
        }
        if (!showBar && !showPercent) throw ConfigurationException(ClaudeStatBundle.message("settings.error.display"))
        val s = ClaudeStatSettings.getInstance().state
        s.showBar = showBar
        s.showPercent = showPercent
        s.barStyle = barStyle.name
        s.ctxShowFull = rowFull
        s.ctxShowTokens = rowTokens
        s.ctxShowModel = rowModel
        s.ctxShowCost = rowCost
        s.ctxShowSubagents = rowSubagents
        s.subShowModel = subModel
        s.subShowTokens = subTokens
        s.subShowCost = subCost
        s.subShowTime = subTime
        s.subShowType = subType
        s.subShowRights = subRights
        s.subShowUsed = subUsed
        s.subShowStatus = subStatus
        setWidgetEnabled(CONTEXT_WIDGET_ID, showCtxWidget)
        setWidgetEnabled(FIVE_HOUR_WIDGET_ID, showFiveHourWidget)
        setWidgetEnabled(SEVEN_DAY_WIDGET_ID, showSevenDayWidget)
        s.ctxYellow = ctx.yellow
        s.ctxOrange = ctx.orange
        s.ctxRed = ctx.red
        s.limYellow = lim.yellow
        s.limOrange = lim.orange
        s.limRed = lim.red
        ProjectSessionTracker.refreshAll()
    }

    override fun reset() {
        loadFromSettings()
        panel?.reset()
    }

    override fun disposeUIResources() {
        panel = null
        stopFields.clear()
    }

    /** Test hooks: set the local copy and sync the UI from it. */
    internal fun setVisibleWidgets(context: Boolean, fiveHour: Boolean, sevenDay: Boolean) {
        showCtxWidget = context; showFiveHourWidget = fiveHour; showSevenDayWidget = sevenDay
        panel?.reset()
    }

    internal fun setBarDisplay(d: BarDisplay) {
        setLocalDisplay(d); panel?.reset()
    }

    internal fun setContextRows(r: ContextRows) {
        setLocalRows(r); panel?.reset()
    }

    internal fun setSubagentRows(r: SubagentRows) {
        setLocalSubagentRows(r); panel?.reset()
    }

    /** Test hook: types [text] into stop field [index] (0..5) as a user would. */
    internal fun typeInto(index: Int, text: String) {
        stopFields[index].text = text
    }

    /** Test hook: sets the local copy and syncs the UI from it. */
    internal fun setStops(ctx: ColorStops, lim: ColorStops) {
        ctxYellow = ctx.yellow; ctxOrange = ctx.orange; ctxRed = ctx.red
        limYellow = lim.yellow; limOrange = lim.orange; limRed = lim.red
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
        statusLabel.icon = when (status) {
            BridgeStatus.CONNECTED -> DotIcon(0.0)
            BridgeStatus.REPLACED_EXTERNALLY -> DotIcon(1.0)
            BridgeStatus.NOT_CONNECTED -> null
        }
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
