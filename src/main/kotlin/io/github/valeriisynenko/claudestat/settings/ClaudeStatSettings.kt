package io.github.valeriisynenko.claudestat.settings

import com.intellij.openapi.components.BaseState
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.SimplePersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service
import io.github.valeriisynenko.claudestat.logic.ColorStops
import io.github.valeriisynenko.claudestat.ui.BarDisplay
import io.github.valeriisynenko.claudestat.ui.ContextRows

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
        var showBar by property(true)
        var showPercent by property(true)
        var ctxShowSession by property(true)
        var ctxShowFull by property(true)
        var ctxShowTokens by property(true)
        var ctxShowModel by property(true)
        var ctxShowCost by property(true)
        var ctxShowUpdated by property(true)
    }

    val contextStops: ColorStops get() = ColorStops(state.ctxYellow, state.ctxOrange, state.ctxRed)
    val limitStops: ColorStops get() = ColorStops(state.limYellow, state.limOrange, state.limRed)
    val barDisplay: BarDisplay get() = BarDisplay(state.showBar, state.showPercent)
    val contextRows: ContextRows
        get() = ContextRows(state.ctxShowSession, state.ctxShowFull, state.ctxShowTokens, state.ctxShowModel, state.ctxShowCost, state.ctxShowUpdated)


    companion object {
        fun getInstance(): ClaudeStatSettings = service()
    }
}
