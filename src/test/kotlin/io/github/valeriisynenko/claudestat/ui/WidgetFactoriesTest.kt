package io.github.valeriisynenko.claudestat.ui

import com.intellij.openapi.wm.StatusBarWidgetFactory
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class WidgetFactoriesTest : BasePlatformTestCase() {
    private val ids = listOf("ClaudeStat.Context", "ClaudeStat.FiveHour", "ClaudeStat.SevenDay")

    fun testThreeFactoriesRegisteredInOrder() {
        val list = StatusBarWidgetFactory.EP_NAME.extensionList
        val positions = ids.map { id -> list.indexOfFirst { it.id == id } }
        assertTrue("all registered: $positions", positions.all { it >= 0 })
        assertEquals(positions.sorted(), positions)
        for (id in ids) assertTrue(list.first { it.id == id }.isAvailable(project))
    }

    fun testDisplayNames() {
        val byId = StatusBarWidgetFactory.EP_NAME.extensionList.associateBy { it.id }
        assertEquals("Stat Claude: Context", byId.getValue(ids[0]).displayName)
        assertEquals("Stat Claude: 5-hour limit", byId.getValue(ids[1]).displayName)
        assertEquals("Stat Claude: 7-day limit", byId.getValue(ids[2]).displayName)
    }

    fun testWidgetsInstantiateWithTrackerViews() {
        val tracker = ProjectSessionTracker.getInstance(project)
        assertEquals("ctx", tracker.context.value.label)
        assertEquals("5h", tracker.fiveHour.value.label)
        assertEquals("7d", tracker.sevenDay.value.label)
        val byId = StatusBarWidgetFactory.EP_NAME.extensionList.associateBy { it.id }
        for (id in ids) {
            val w = byId.getValue(id).createWidget(project)
            assertEquals(id, w.ID())
            w.dispose()
        }
    }
}
