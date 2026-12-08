package io.github.valeriisynenko.claudestat.ui

import java.awt.Dimension
import java.awt.Point

/** Where the usage popup goes, relative to the widget's top-left corner. */
internal object PopupPlacement {
    /** Horizontally centred on the widget, fully above it with [gap] pixels to spare, so the status bar stays visible. */
    fun above(widgetWidth: Int, popup: Dimension, gap: Int): Point =
        Point(widgetWidth / 2 - popup.width / 2, -popup.height - gap)
}
