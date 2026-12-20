package io.github.valeriisynenko.claudestat.settings

import com.intellij.openapi.components.BaseState
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.SimplePersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service
import io.github.valeriisynenko.claudestat.logic.ColorStops
import io.github.valeriisynenko.claudestat.ui.BarDisplay
import io.github.valeriisynenko.claudestat.ui.BarStyle
import io.github.valeriisynenko.claudestat.ui.CONTEXT_WIDGET_ID
import io.github.valeriisynenko.claudestat.ui.FIVE_HOUR_WIDGET_ID
import io.github.valeriisynenko.claudestat.ui.SEVEN_DAY_WIDGET_ID
import io.github.valeriisynenko.claudestat.ui.ContextRows
import io.github.valeriisynenko.claudestat.ui.SubagentRows

@State(name = "ClaudeStatSettings", storages = [Storage("claudeStat.xml")])
@Service(Service.Level.APP)
class ClaudeStatSettings : SimplePersistentStateComponent<ClaudeStatSettings.State>(State()) {
    class State : BaseState() {
        var ctxYellow by property(70)
        var ctxOrange by property(85)
        var ctxRed by property(95)
        var limYellow by property(75)
        var limOrange by property(90)
        var limRed by property(97)
        var onboardingDismissed by property(false)
        var showContextWidget by property(true)
        var showFiveHourWidget by property(true)
        var showSevenDayWidget by property(true)
        var showBar by property(true)
        var showPercent by property(true)
        /** [BarStyle] name; an unknown value reads as LINE. */
        var barStyle by string(BarStyle.LINE.name)
        var ctxShowFull by property(true)
        var ctxShowTokens by property(true)
        var ctxShowModel by property(true)
        var ctxShowCost by property(true)
        var ctxShowSubagents by property(true)
        var subShowModel by property(true)
        var subShowTokens by property(true)
        var subShowCost by property(true)
        var subShowTime by property(true)
        var subShowType by property(true)
        var subShowRights by property(true)
        var subShowUsed by property(true)
        var subShowStatus by property(true)
    }

    val contextStops: ColorStops get() = ColorStops(state.ctxYellow, state.ctxOrange, state.ctxRed)
    val limitStops: ColorStops get() = ColorStops(state.limYellow, state.limOrange, state.limRed)
    fun isWidgetVisible(id: String): Boolean = when (id) {
        CONTEXT_WIDGET_ID -> state.showContextWidget
        FIVE_HOUR_WIDGET_ID -> state.showFiveHourWidget
        SEVEN_DAY_WIDGET_ID -> state.showSevenDayWidget
        else -> true
    }

    fun setWidgetVisible(id: String, visible: Boolean) {
        when (id) {
            CONTEXT_WIDGET_ID -> state.showContextWidget = visible
            FIVE_HOUR_WIDGET_ID -> state.showFiveHourWidget = visible
            SEVEN_DAY_WIDGET_ID -> state.showSevenDayWidget = visible
        }
    }

    val barDisplay: BarDisplay
        get() = BarDisplay(state.showBar, state.showPercent, BarStyle.entries.firstOrNull { it.name == state.barStyle } ?: BarStyle.LINE)
    val contextRows: ContextRows
        get() = ContextRows(state.ctxShowFull, state.ctxShowTokens, state.ctxShowModel, state.ctxShowCost, state.ctxShowSubagents)
    val subagentRows: SubagentRows
        get() = with(state) {
            SubagentRows(subShowModel, subShowTokens, subShowCost, subShowTime, subShowType, subShowRights, subShowUsed, subShowStatus)
        }


    companion object {
        fun getInstance(): ClaudeStatSettings = service()
    }
}
