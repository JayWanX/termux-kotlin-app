package com.termux.app.terminal

/**
 * How wide a side panel should be.
 *
 * One rule for both panels. They are the same kind of object — a sheet that slides over the terminal
 * and leaves it visible — and they can be open at the same time, so two independently tuned widths
 * made the screen read as lopsided: the session list was noticeably wider than the assistant for no
 * reason the user could see.
 *
 * The single value therefore has to satisfy both: wide enough that a session row's name and its
 * ellipsised path stay readable, narrow enough that opening both still leaves the terminal usable.
 *
 * Pure arithmetic so the rule is testable without a real screen, and so the tests pin the shipped
 * constants instead of a copy of them that can drift.
 */
object SidePanelMetrics {

    /** Share of the screen width each panel targets. */
    const val WIDTH_FRACTION = 0.36f

    /**
     * Upper bound on the floor, as a share of the screen width.
     *
     * The floor exists so a panel is never a sliver on a narrow phone. On a high-density device a fixed
     * dp floor resolves to most of the width and turns the side panel back into a full-screen cover, so
     * it is clamped here — and clamped to the same fraction as the target, which is what keeps the two
     * panels equal on those devices too.
     */
    const val FLOOR_FRACTION = 0.36f

    /** The floor in dp, before [FLOOR_FRACTION] clamps it. */
    const val FLOOR_DP = 240

    /** The ceiling in dp, so a panel stays a side sheet on tablets. */
    const val CEILING_DP = 420

    /**
     * @param screenWidthPx the display width in pixels.
     * @param density the display density, used to convert the dp bounds.
     */
    fun widthPx(screenWidthPx: Int, density: Float): Int {
        if (screenWidthPx <= 0) return 0
        val target = (screenWidthPx * WIDTH_FRACTION).toInt()
        val floor = minOf((FLOOR_DP * density).toInt(), (screenWidthPx * FLOOR_FRACTION).toInt())
        val ceiling = minOf((CEILING_DP * density).toInt(), screenWidthPx)
        return maxOf(target, floor).coerceAtMost(ceiling)
    }
}
