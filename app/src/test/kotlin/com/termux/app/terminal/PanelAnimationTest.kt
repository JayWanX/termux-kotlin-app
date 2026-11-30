package com.termux.app.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for the panel reveal geometry.
 *
 * The reveal has to resume from where the finger left the sheet. Starting from the edge instead replays
 * the whole slide after the drag has already happened, which reads as the panel jumping away and coming
 * back — the specific thing that made the gesture feel detached.
 */
class PanelAnimationTest {

    @Test
    fun `a reveal with no drag starts fully off screen`() {
        assertEquals(300f, PanelAnimation.revealStartOffset(travelPx = 300f, draggedPx = 0f))
    }

    @Test
    fun `a reveal resumes from the distance already travelled`() {
        assertEquals(200f, PanelAnimation.revealStartOffset(travelPx = 300f, draggedPx = 100f))
    }

    @Test
    fun `a drag past the panel width starts at zero rather than overshooting`() {
        // A long pull may exceed the sheet's width; the offset must clamp instead of flipping sign and
        // sliding the panel in from the wrong side.
        assertEquals(0f, PanelAnimation.revealStartOffset(travelPx = 300f, draggedPx = 500f))
    }

    @Test
    fun `a negative drag is ignored`() {
        assertEquals(300f, PanelAnimation.revealStartOffset(travelPx = 300f, draggedPx = -80f))
    }

    @Test
    fun `a zero-width panel has nothing to animate`() {
        assertEquals(0f, PanelAnimation.revealStartOffset(travelPx = 0f, draggedPx = 50f))
    }

    @Test
    fun `reveal and dismiss use different curves`() {
        // Not an assertion about the curve's shape: Robolectric's PathInterpolator returns 0 for every
        // input, so the actual easing cannot be measured here and pretending otherwise would be a test
        // that always passes. What is worth pinning is that the two directions are not accidentally the
        // same object — a copy-paste that pointed both at one curve would make every open feel like a
        // close.
        assertTrue(PanelAnimation.REVEAL !== PanelAnimation.DISMISS)
    }

    @Test
    fun `the duration is short enough to feel immediate`() {
        assertTrue(PanelAnimation.DURATION_MS in 120L..260L)
    }

    @Test
    fun `the scrim fades over the same time as the sheet moves`() {
        // Otherwise the dim arrives before the panel it belongs to, which reads as a flicker.
        assertEquals(PanelAnimation.DURATION_MS, PanelAnimation.SCRIM_DURATION_MS)
    }
}
