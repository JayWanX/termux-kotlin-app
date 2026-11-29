package com.termux.app.terminal

/**
 * Geometry for the edge gesture strips.
 *
 * Pure arithmetic, so the platform's rules about gesture exclusions can be pinned by tests instead of
 * being discovered on a device. Two of those rules are easy to get wrong and silent when wrong:
 * an exclusion may not cover a whole screen edge, and only a limited area in total may be claimed per
 * screen. Violating either does not raise an error — the system simply ignores the rectangle, and the
 * edge swipe quietly turns into Back.
 *
 * The area budget is per *screen*, not per edge, which matters now that both edges can be claimed at
 * once: the session panel on the left and the assistant on the right. Each fits alone; together they can
 * breach the cap and lose both, so the two are computed as one problem.
 */
object GestureStrip {

    /**
     * The tallest band the platform accepts on a single edge, in dp.
     *
     * Documented ceiling; exceeding it makes the whole exclusion be dropped.
     */
    const val MAX_BAND_HEIGHT_DP = 200

    /**
     * Total exclusion area an app may claim per screen, as a fraction of the display area.
     *
     * The platform allows 200dp on one edge, and in aggregate only a small share of the screen. Both
     * limits are checked here so a caller cannot accidentally exceed one while satisfying the other.
     */
    const val MAX_TOTAL_AREA_FRACTION = 0.05f

    /**
     * The band to claim on the right edge.
     *
     * @param widthPx the view width.
     * @param heightPx the view height.
     * @param stripWidthPx how far from the edge the app wants to keep.
     * @param density display density, to convert [MAX_BAND_HEIGHT_DP].
     * @return the rectangle to exclude, or null when no legal rectangle exists.
     */
    fun exclusionRect(
        widthPx: Int,
        heightPx: Int,
        stripWidthPx: Int,
        density: Float,
    ): Rect? = exclusionRects(widthPx, heightPx, 0, stripWidthPx, density).lastOrNull()

    /**
     * The bands to claim, given what each edge wants.
     *
     * Both edges share one band height because the area cap is a screen-wide budget: the honest limit is
     * computed over the *sum* of the claimed widths, not each width alone. Claiming 56dp on both edges of
     * a phone stays well inside the cap at 200dp of height, but on a short window the area limit binds
     * first and both bands shrink together rather than one of them being dropped silently.
     *
     * @param leftWidthPx how far from the left edge to claim; 0 claims nothing.
     * @param rightWidthPx the same for the right edge.
     * @return the rectangles to exclude, leftmost first; empty when nothing may be claimed.
     */
    fun exclusionRects(
        widthPx: Int,
        heightPx: Int,
        leftWidthPx: Int,
        rightWidthPx: Int,
        density: Float,
    ): List<Rect> {
        if (widthPx <= 0 || heightPx <= 0 || density <= 0f) return emptyList()
        // A strip as wide as the view cannot be expressed as a rectangle inside it.
        val left = if (leftWidthPx <= 0 || leftWidthPx >= widthPx) 0 else leftWidthPx
        val right = if (rightWidthPx <= 0 || rightWidthPx >= widthPx) 0 else rightWidthPx
        if (left == 0 && right == 0) return emptyList()

        // An exclusion spanning the whole edge is rejected, so a band must stop short of the edge length
        // even when it would otherwise be tall enough.
        val maxHeight = minOf(heightPx - 1, (MAX_BAND_HEIGHT_DP * density).toInt())
        if (maxHeight <= 0) return emptyList()

        val claimedWidth = left + right
        val maxArea = widthPx.toLong() * heightPx * MAX_TOTAL_AREA_FRACTION
        val areaLimitedHeight = (maxArea / claimedWidth).toInt()
        val bandHeight = minOf(maxHeight, areaLimitedHeight)
        if (bandHeight <= 0) return emptyList()

        // Centred, so a swipe near the top or bottom is lost equally on both edges rather than on one.
        val top = (heightPx - bandHeight) / 2
        val bottom = top + bandHeight
        return buildList {
            if (left > 0) add(Rect(0, top, left, bottom))
            if (right > 0) add(Rect(widthPx - right, top, widthPx, bottom))
        }
    }

    /** A plain rectangle, kept here so this file stays free of Android types. */
    data class Rect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width: Int get() = right - left
        val height: Int get() = bottom - top
        val area: Long get() = width.toLong() * height
    }
}
