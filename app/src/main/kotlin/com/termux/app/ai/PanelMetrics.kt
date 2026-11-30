package com.termux.app.ai

import com.termux.app.terminal.SidePanelMetrics

/**
 * How wide the assistant side panel should be.
 *
 * Delegates to [SidePanelMetrics], which is shared with the session list. The two panels can be open at
 * the same time, and separate width rules made the screen lopsided — the session list was noticeably
 * wider than the assistant for no reason the user could see.
 *
 * Kept as a named entry point so the assistant's call sites keep reading naturally; the arithmetic and
 * its constants live in one place.
 */
object PanelMetrics {

    /** @see SidePanelMetrics.WIDTH_FRACTION */
    const val WIDTH_FRACTION = SidePanelMetrics.WIDTH_FRACTION

    /** @see SidePanelMetrics.FLOOR_DP */
    const val FLOOR_DP = SidePanelMetrics.FLOOR_DP

    /** @see SidePanelMetrics.CEILING_DP */
    const val CEILING_DP = SidePanelMetrics.CEILING_DP

    /**
     * @param screenWidthPx the display width in pixels.
     * @param density the display density, used to convert the dp bounds.
     */
    fun widthPx(screenWidthPx: Int, density: Float): Int =
        SidePanelMetrics.widthPx(screenWidthPx, density)
}
