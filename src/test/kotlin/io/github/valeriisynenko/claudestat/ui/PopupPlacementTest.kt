package io.github.valeriisynenko.claudestat.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.awt.Dimension
import java.awt.Point
import java.awt.Rectangle

class PopupPlacementTest {
    @Test fun centeredAboveWidgetWithGap() =
        assertEquals(Point(50 - 150, -200 - 6), PopupPlacement.above(widgetWidth = 100, popup = Dimension(300, 200), gap = 6))

    @Test fun narrowPopupStillCentered() =
        assertEquals(Point(10, -46), PopupPlacement.above(widgetWidth = 100, popup = Dimension(80, 40), gap = 6))

    private val screen = Rectangle(0, 0, 1920, 1080)

    // Bottom edges line up, so the side popup sits on the same line as the details popup, above the status bar.
    @Test fun rightWhenFitsBottomAligned() =
        assertEquals(Point(1006, 800 - 200), PopupPlacement.beside(Rectangle(600, 500, 400, 300), Dimension(300, 200), screen, gap = 6))

    @Test fun leftAtRightEdge() =
        assertEquals(Point(1500 - 6 - 300, 800 - 200), PopupPlacement.beside(Rectangle(1500, 500, 400, 300), Dimension(300, 200), screen, gap = 6))

    @Test fun tallerThanAnchorGrowsUpwardButStaysOnScreen() =
        assertEquals(Point(1006, 0), PopupPlacement.beside(Rectangle(600, 100, 400, 200), Dimension(300, 500), screen, gap = 6))
}
