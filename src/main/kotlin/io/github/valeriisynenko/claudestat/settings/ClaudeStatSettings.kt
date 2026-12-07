package io.github.valeriisynenko.claudestat.settings

import com.intellij.openapi.components.BaseState
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.SimplePersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service
import io.github.valeriisynenko.claudestat.logic.Thresholds

@State(name = "ClaudeStatSettings", storages = [Storage("claudeStat.xml")])
@Service(Service.Level.APP)
class ClaudeStatSettings : SimplePersistentStateComponent<ClaudeStatSettings.State>(State()) {
    class State : BaseState() {
        var ctxWarn by property(70)
        var ctxCritical by property(85)
        var limWarn by property(75)
        var limCritical by property(90)
        var onboardingDismissed by property(false)
    }

    val contextThresholds: Thresholds get() = Thresholds(state.ctxWarn, state.ctxCritical)
    val limitThresholds: Thresholds get() = Thresholds(state.limWarn, state.limCritical)

    companion object {
        fun getInstance(): ClaudeStatSettings = service()
    }
}
