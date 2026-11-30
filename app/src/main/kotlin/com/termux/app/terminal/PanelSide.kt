package com.termux.app.terminal

/**
 * Which screen edge a side panel attaches to.
 *
 * The session list and the assistant are the same kind of thing — a sheet that slides in over the
 * terminal and leaves the rest of it visible — so they share the show/hide mechanics and the gesture
 * rules. Only the edge differs, and getting it wrong is not cosmetic: a panel anchored to the wrong side
 * slides in from where the user is not reaching, and a dismiss gesture tuned for one edge closes the
 * other panel on the way past it.
 */
enum class PanelSide {
    LEFT,
    RIGHT;

    /** The direction a dismiss drag travels, i.e. the way the panel leaves by. */
    fun dismissDirection(): Float = if (this == LEFT) -1f else 1f
}

/**
 * How wide the session list panel should be.
 *
 * Delegates to [SidePanelMetrics]: the session list and the assistant are both openable at once, and a
 * separately tuned width made them visibly unequal. Kept as a named entry point so call sites say what
 * they mean; the arithmetic lives in one place.
 */
object SessionPanelMetrics {

    /** @see SidePanelMetrics.WIDTH_FRACTION */
    const val WIDTH_FRACTION = SidePanelMetrics.WIDTH_FRACTION

    /** @see SidePanelMetrics.FLOOR_DP */
    const val FLOOR_DP = SidePanelMetrics.FLOOR_DP

    /** @see SidePanelMetrics.CEILING_DP */
    const val CEILING_DP = SidePanelMetrics.CEILING_DP

    fun widthPx(screenWidthPx: Int, density: Float): Int =
        SidePanelMetrics.widthPx(screenWidthPx, density)
}
