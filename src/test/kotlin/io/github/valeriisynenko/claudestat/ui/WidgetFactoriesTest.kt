package io.github.valeriisynenko.claudestat.ui

import com.intellij.openapi.wm.StatusBarWidgetFactory
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class WidgetFactoriesTest : BasePlatformTestCase() {
    fun testFactoriesRegisteredAndAvailable() {
        val byId = StatusBarWidgetFactory.EP_NAME.extensionList.associateBy { it.id }
        for (id in listOf("ClaudeStat.Context", "ClaudeStat.Limits")) {
            val f = byId[id]
            assertNotNull("factory $id not registered", f)
            assertTrue(f!!.isAvailable(project))
        }
    }

    fun testWidgetsInstantiateWithTrackerViews() {
        val tracker = ProjectSessionTracker.getInstance(project)
        assertTrue(tracker.context.value.text.startsWith("ctx"))
        assertNotNull(tracker.limits.value)
        val ctx = ContextWidgetFactory().createWidget(project)
        val lim = LimitsWidgetFactory().createWidget(project)
        assertEquals("ClaudeStat.Context", ctx.ID())
        assertEquals("ClaudeStat.Limits", lim.ID())
        ctx.dispose()
        lim.dispose()
    }
}
