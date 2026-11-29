package com.termux.app.terminal

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for the side-panel gesture rules.
 *
 * The session panel is the first panel on the *left* edge, so the interesting cases are the ones where a
 * copy of the assistant's right-edge code would get the sign wrong: an open drag that goes the wrong way,
 * a dismiss that closes the panel by dragging it further in. Those are asserted explicitly rather than
 * assumed from the right-edge tests in [com.termux.app.ai.EdgeSwipeTest].
 */
class PanelGestureTest {

    private val threshold = 18f
    private val drift = 40f
    private val maxVertical = 0.8f

    // ------------------------------------------------------------ start zone

    @Test
    fun `a left panel accepts a drag starting at the left edge`() {
        assertTrue(
            PanelGesture.startsInEdgeZone(
                startX = 4f, rootWidthPx = 1080, side = PanelSide.LEFT, innerWidthPx = 154f,
            ),
        )
    }

    @Test
    fun `a left panel accepts a drag starting 50dp in`() {
        assertTrue(
            PanelGesture.startsInEdgeZone(
                startX = 150f, rootWidthPx = 1080, side = PanelSide.LEFT, innerWidthPx = 154f,
            ),
        )
    }

    @Test
    fun `a left panel rejects the middle of the screen`() {
        assertFalse(
            PanelGesture.startsInEdgeZone(
                startX = 540f, rootWidthPx = 1080, side = PanelSide.LEFT, innerWidthPx = 154f,
            ),
        )
    }

    @Test
    fun `a right panel measures from the other side`() {
        val inner = 154f
        assertTrue(
            PanelGesture.startsInEdgeZone(1076f, 1080, PanelSide.RIGHT, inner),
        )
        assertFalse(
            PanelGesture.startsInEdgeZone(4f, 1080, PanelSide.RIGHT, inner),
        )
    }

    @Test
    fun `a degenerate zone accepts nothing on either edge`() {
        assertFalse(PanelGesture.startsInEdgeZone(4f, 1080, PanelSide.LEFT, 0f))
        assertFalse(PanelGesture.startsInEdgeZone(4f, 0, PanelSide.LEFT, 154f))
        assertFalse(PanelGesture.startsInEdgeZone(1076f, 1080, PanelSide.RIGHT, -1f))
    }

    // ---------------------------------------------------------------- open

    @Test
    fun `a rightward flick opens a left panel`() {
        assertTrue(PanelGesture.shouldOpen(deltaX = 20f, side = PanelSide.LEFT, thresholdPx = threshold))
    }

    @Test
    fun `a leftward flick opens a right panel`() {
        assertTrue(PanelGesture.shouldOpen(deltaX = -20f, side = PanelSide.RIGHT, thresholdPx = threshold))
    }

    @Test
    fun `a left panel does not open on a leftward drag`() {
        // The sign error this test exists for: dragging out of a left panel is a dismiss, never an open.
        assertFalse(PanelGesture.shouldOpen(deltaX = -60f, side = PanelSide.LEFT, thresholdPx = threshold))
    }

    @Test
    fun `a right panel does not open on a rightward drag`() {
        assertFalse(PanelGesture.shouldOpen(deltaX = 60f, side = PanelSide.RIGHT, thresholdPx = threshold))
    }

    @Test
    fun `a short drag does not open`() {
        assertFalse(PanelGesture.shouldOpen(deltaX = 10f, side = PanelSide.LEFT, thresholdPx = threshold))
    }

    @Test
    fun `a vertical scroll near the left edge does not open`() {
        assertFalse(
            PanelGesture.shouldOpen(
                deltaX = 30f, side = PanelSide.LEFT, thresholdPx = threshold,
                dyDriftPx = 60f, maxDriftPx = drift,
            ),
        )
    }

    @Test
    fun `a diagonal drag that scrolls as much as it reaches does not open`() {
        assertFalse(
            PanelGesture.shouldOpen(
                deltaX = 30f, side = PanelSide.LEFT, thresholdPx = threshold,
                dyDriftPx = 25f, maxDriftPx = drift, maxVerticalToHorizontal = maxVertical,
            ),
        )
    }

    @Test
    fun `a flick that clearly leads horizontally opens despite the ratio check`() {
        assertTrue(
            PanelGesture.shouldOpen(
                deltaX = 40f, side = PanelSide.LEFT, thresholdPx = threshold,
                dyDriftPx = 20f, maxDriftPx = drift, maxVerticalToHorizontal = maxVertical,
            ),
        )
    }

    @Test
    fun `a degenerate threshold never opens`() {
        assertFalse(PanelGesture.shouldOpen(deltaX = 100f, side = PanelSide.LEFT, thresholdPx = 0f))
    }

    // -------------------------------------------------------------- dismiss

    @Test
    fun `swiping left inside a left panel dismisses it`() {
        assertTrue(
            PanelGesture.shouldClose(
                accumulatedDx = -80f, side = PanelSide.LEFT, thresholdPx = 40f,
            ),
        )
    }

    @Test
    fun `swiping right inside a left panel does not dismiss it`() {
        // That is the direction the panel opened from; treating it as a dismiss would close the panel the
        // moment the user reaches further into it.
        assertFalse(
            PanelGesture.shouldClose(
                accumulatedDx = 80f, side = PanelSide.LEFT, thresholdPx = 40f,
            ),
        )
    }

    @Test
    fun `swiping right inside a right panel dismisses it`() {
        assertTrue(
            PanelGesture.shouldClose(
                accumulatedDx = 80f, side = PanelSide.RIGHT, thresholdPx = 40f,
            ),
        )
    }

    @Test
    fun `a short drag does not dismiss`() {
        assertFalse(
            PanelGesture.shouldClose(
                accumulatedDx = -10f, side = PanelSide.LEFT, thresholdPx = 40f,
            ),
        )
    }

    @Test
    fun `a drag that wanders down as it goes out does not dismiss`() {
        assertFalse(
            PanelGesture.shouldClose(
                accumulatedDx = -90f, side = PanelSide.LEFT, thresholdPx = 40f,
                accumulatedDy = 80f, maxVerticalRatio = 0.67f,
            ),
        )
    }

    @Test
    fun `a mostly horizontal push still dismisses with the ratio check`() {
        assertTrue(
            PanelGesture.shouldClose(
                accumulatedDx = -90f, side = PanelSide.LEFT, thresholdPx = 40f,
                accumulatedDy = 20f, maxVerticalRatio = 0.67f,
            ),
        )
    }

    @Test
    fun `a degenerate threshold never dismisses`() {
        assertFalse(
            PanelGesture.shouldClose(
                accumulatedDx = -100f, side = PanelSide.LEFT, thresholdPx = 0f,
            ),
        )
    }
}
