package io.github.valeriisynenko.claudestat.settings

import com.intellij.openapi.components.BaseState
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.SimplePersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service
import io.github.valeriisynenko.claudestat.logic.ColorStops
import io.github.valeriisynenko.claudestat.logic.Thresholds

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
    }

    val contextStops: ColorStops get() = ColorStops(state.ctxYellow, state.ctxOrange, state.ctxRed)
    val limitStops: ColorStops get() = ColorStops(state.limYellow, state.limOrange, state.limRed)

    // Transitional: the widgets still read two-level thresholds until they switch to ColorStops.
    val contextThresholds: Thresholds get() = Thresholds(state.ctxYellow, state.ctxOrange)
    val limitThresholds: Thresholds get() = Thresholds(state.limYellow, state.limOrange)

    companion object {
        fun getInstance(): ClaudeStatSettings = service()
    }
}
