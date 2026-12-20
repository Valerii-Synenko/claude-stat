package io.github.valeriisynenko.claudestat.ui

import com.intellij.util.ui.JBUI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.swing.JButton
import javax.swing.JScrollBar

class ThinScrollBarUITest {
    private fun bar() = JScrollBar(JScrollBar.VERTICAL).apply { setUI(ThinScrollBarUI()) }

    @Test fun verticalBarIsThin() {
        assertEquals(JBUI.scale(ThinScrollBarUI.THICKNESS), bar().preferredSize.width)
    }

    @Test fun hasNoArrowButtons() {
        val buttons = bar().components.filterIsInstance<JButton>()
        assertTrue(buttons.all { it.preferredSize.width == 0 && it.preferredSize.height == 0 })
    }
}
