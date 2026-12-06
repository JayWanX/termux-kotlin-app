package com.termux.app.terminal

/**
 * The tuning shared by both side panels' edge gestures.
 *
 * The two panels live in different packages — the session list here, the assistant in `com.termux.app.ai`
 * — and each kept its own copy of four numbers. They happened to match, but nothing made them match:
 * a change to one was invisible to the other, and the two edges drifted apart every time only one of
 * them was retuned. "The right edge is harder to trigger than the left" is exactly the report that
 * produces, and it is not a difference any of the thresholds below actually expressed.
 *
 * One object, read by both, means the two edges cannot disagree: there is nothing to keep in sync.
 *
 * The numbers themselves are unchanged from what the assistant had already settled on. The earlier
 * history — a 40dp swipe inside a 20dp strip, then 18dp, then 10dp — is recorded on
 * [com.termux.app.ai.EdgeSwipe.shouldOpen], which is where the reasoning belongs; this type only fixes
 * the values in one place so a caller cannot tune one edge in isolation.
 */
object SideEdgeGesture {

    /**
     * How far from an edge a drag may start and still count as reaching for the panel.
     *
     * Wider than the system's own gesture zone on purpose. The system claims roughly the outermost 20dp
     * as Back and only partly honours a gesture exclusion (the platform caps the band at 200dp of
     * height), so a swipe starting at the top or bottom of the screen is lost as Back unless the
     * accepted zone extends inwards. At 56dp most of the band was consumed by the system's share and
     * the panel was fiddly to pull out; 88dp leaves a comfortable thumb-sized strip.
     */
    const val EDGE_ZONE_DP = 88f

    /** Width of the strip kept away from the system Back gesture. Equal to [EDGE_ZONE_DP] on purpose. */
    const val EXCLUSION_WIDTH_DP = 88

    /**
     * Horizontal travel that counts as a deliberate open.
     *
     * 10dp is the shortest distance that cannot be confused with a tap, so the panel comes out on the
     * flick the hand was already making.
     */
    const val OPEN_THRESHOLD_DP = 10f

    /** Vertical travel still tolerated during a horizontal edge swipe. */
    const val MAX_DRIFT_DP = 40f

    /**
     * The vertical drift must stay below this fraction of the horizontal travel.
     *
     * The absolute ceiling alone is not enough once the zone is this wide: a drag 30dp across and 25dp
     * down stays under 40dp but is a scroll, not a reach for the edge.
     */
    const val MAX_VERTICAL_TO_HORIZONTAL = 0.8f

    /**
     * Horizontal travel that dismisses an open panel.
     *
     * Under the old 48dp, dismissing was reported as harder than opening.
     */
    const val DISMISS_THRESHOLD_DP = 32f
}
