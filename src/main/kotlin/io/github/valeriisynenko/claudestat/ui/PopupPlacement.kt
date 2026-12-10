package io.github.valeriisynenko.claudestat.ui

import java.awt.Dimension
import java.awt.Point
import java.awt.Rectangle

/** Where the usage popup goes, relative to the widget's top-left corner. */
internal object PopupPlacement {
    /** Horizontally centred on the widget, fully above it with [gap] pixels to spare, so the status bar stays visible. */
    fun above(widgetWidth: Int, popup: Dimension, gap: Int): Point =
        Point(widgetWidth / 2 - popup.width / 2, -popup.height - gap)

    /**
     * Screen position for a popup next to [anchor] (the details popup): to the right when it fits on [screen], else to
     * the left. Bottom edges line up, so both popups sit on one line above the status bar; a taller popup grows upward.
     */
    fun beside(anchor: Rectangle, popup: Dimension, screen: Rectangle, gap: Int): Point {
        val right = anchor.x + anchor.width + gap
        val x = if (right + popup.width <= screen.x + screen.width) right else anchor.x - gap - popup.width
        val y = (anchor.y + anchor.height - popup.height).coerceAtLeast(screen.y)
        return Point(x, y)
    }
}
