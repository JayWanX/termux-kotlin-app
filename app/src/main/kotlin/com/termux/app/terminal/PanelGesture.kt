package com.termux.app.terminal

import kotlin.math.abs

/**
 * The gesture rules for a side panel.
 *
 * Kept separate from [com.termux.app.ai.EdgeSwipe], which encodes the assistant's tuning: the two panels
 * are opened by the same *kind* of gesture from opposite edges, and one shared object would make every
 * threshold change a decision about both. What is shared is the shape — a drag starting near an edge and
 * moving inwards opens, a drag inside the panel moving back outwards closes — and the direction sign is
 * applied rather than assumed, which is exactly the bug a copy-paste of the right-edge code would have.
 */
object PanelGesture {

    /**
     * Whether a drag began close enough to [side]'s edge to belong to that panel.
     *
     * @param startX x coordinate where the drag began, in the root's coordinates.
     * @param rootWidthPx width of the container the gesture is measured in.
     * @param innerWidthPx how far from the edge a drag may start and still count.
     */
    fun startsInEdgeZone(
        startX: Float,
        rootWidthPx: Int,
        side: PanelSide,
        innerWidthPx: Float,
    ): Boolean {
        if (rootWidthPx <= 0 || innerWidthPx <= 0f) return false
        val fromEdge = if (side == PanelSide.LEFT) startX else rootWidthPx - startX
        return fromEdge <= innerWidthPx
    }

    /**
     * Whether a drag that began on [side]'s edge should open the panel.
     *
     * Travel is measured relative to the edge, so a left panel opens on a rightward drag and a right
     * panel on a leftward one. Both an absolute ceiling and a horizontal-dominance ratio apply: the wide
     * start zone overlaps ordinary terminal scrolling, and a scroll that happens to drift sideways must
     * not be read as a reach for the panel.
     *
     * @param deltaX horizontal travel since the drag began.
     * @param thresholdPx travel that counts as deliberate.
     * @param dyDriftPx vertical travel over the same drag.
     * @param maxDriftPx vertical travel still tolerated.
     * @param maxVerticalToHorizontal the vertical drift must stay below this fraction of the horizontal
     *   travel; 0 disables the check.
     */
    fun shouldOpen(
        deltaX: Float,
        side: PanelSide,
        thresholdPx: Float,
        dyDriftPx: Float = 0f,
        maxDriftPx: Float = Float.MAX_VALUE,
        maxVerticalToHorizontal: Float = 0f,
    ): Boolean {
        if (thresholdPx <= 0f) return false
        // Travel into the screen: rightward for a left panel, leftward for a right one.
        val inwards = if (side == PanelSide.LEFT) deltaX else -deltaX
        if (inwards < thresholdPx) return false
        val drift = abs(dyDriftPx)
        if (drift > maxDriftPx) return false
        return maxVerticalToHorizontal <= 0f || drift <= inwards * maxVerticalToHorizontal
    }

    /**
     * Whether a drag inside the open panel should dismiss it.
     *
     * Measured towards the panel's own edge, and requiring the horizontal component to dominate so a
     * diagonal drag through the transcript reads as a scroll rather than a dismissal.
     *
     * @param accumulatedDx horizontal travel since the drag began.
     * @param thresholdPx travel that counts as deliberate.
     * @param accumulatedDy vertical travel over the same drag.
     * @param maxVerticalRatio how much the vertical may be relative to the horizontal; 0 disables it.
     */
    fun shouldClose(
        accumulatedDx: Float,
        side: PanelSide,
        thresholdPx: Float,
        accumulatedDy: Float = 0f,
        maxVerticalRatio: Float = 0f,
    ): Boolean {
        if (thresholdPx <= 0f) return false
        val outwards = accumulatedDx * side.dismissDirection()
        if (outwards <= thresholdPx) return false
        return maxVerticalRatio <= 0f || abs(accumulatedDy) <= outwards * maxVerticalRatio
    }
}
