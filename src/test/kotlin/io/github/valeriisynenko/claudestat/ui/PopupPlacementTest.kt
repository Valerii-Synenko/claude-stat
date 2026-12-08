package io.github.valeriisynenko.claudestat.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.awt.Dimension
import java.awt.Point

class PopupPlacementTest {
    @Test fun centeredAboveWidgetWithGap() =
        assertEquals(Point(50 - 150, -200 - 6), PopupPlacement.above(widgetWidth = 100, popup = Dimension(300, 200), gap = 6))

    @Test fun narrowPopupStillCentered() =
        assertEquals(Point(10, -46), PopupPlacement.above(widgetWidth = 100, popup = Dimension(80, 40), gap = 6))
}
