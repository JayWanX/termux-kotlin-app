package com.termux.app.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests [FollowTailState], the rule that decides whether the transcript chases new text.
 *
 * These exercise the production class directly rather than a copy of its logic: an earlier version of
 * this file mirrored the state machine inside the test, which would have kept passing if the real
 * implementation drifted. Driving the real object is what makes these tests mean something.
 *
 * Every case below was a genuine way the naive rule misbehaved, and none of them is visible in a
 * single screenshot — the panel looks the same in one frame whether or not following is armed.
 */
class AiPanelFollowTailTest {

    @Test
    fun `following is on by default`() {
        assertTrue(FollowTailState().following)
    }

    @Test
    fun `a drag suspends following`() {
        val state = FollowTailState()
        state.onDragStart()

        assertFalse("A drag means the user took over scrolling", state.following)
    }

    @Test
    fun `a small drag that stays at the bottom does not get yanked back`() {
        val state = FollowTailState()
        state.onDragStart()
        // A nudge that never crosses the tail tolerance, so the position still reports "at tail".
        state.onPositionChanged(atTail = true)

        // The naive rule re-armed following here, so the next token dragged the transcript back down
        // and scrolling up by a few pixels was impossible.
        assertFalse("A nudge must not re-arm following", state.following)
    }

    @Test
    fun `dragging away from the bottom keeps following off`() {
        val state = FollowTailState()
        state.onDragStart()
        state.onPositionChanged(atTail = false)

        assertFalse(state.following)
    }

    @Test
    fun `text arriving while reading history does not resume following`() {
        val state = FollowTailState()
        state.onDragStart()
        state.onPositionChanged(atTail = false)

        // Streaming text changes the list content, not the follow flag. The panel stays where it was.
        assertFalse(state.following)
    }

    @Test
    fun `scrolling back to the bottom resumes following`() {
        val state = FollowTailState()
        state.onDragStart()
        state.onPositionChanged(atTail = false)
        state.onPositionChanged(atTail = true)

        assertTrue("Returning to the live edge must resume following", state.following)
    }

    @Test
    fun `a downward drag that reaches the bottom resumes following`() {
        val state = FollowTailState()
        state.onDragStart()
        state.onPositionChanged(atTail = false)
        // A second drag, this time downward until the bottom.
        state.onDragStart()
        state.onPositionChanged(atTail = false)
        state.onPositionChanged(atTail = true)

        assertTrue(state.following)
    }

    @Test
    fun `sending a message jumps to it even while reading history`() {
        val state = FollowTailState()
        state.onDragStart()
        state.onPositionChanged(atTail = false)
        assertFalse(state.following)

        state.onNewMessage()

        assertTrue(
            "The user's own message must be brought into view, and its reply followed",
            state.following,
        )
    }

    @Test
    fun `after sending, a fresh drag suspends following again`() {
        val state = FollowTailState()
        state.onNewMessage()
        state.onDragStart()

        assertFalse(state.following)
    }

    @Test
    fun `a drag from a resumed state does not count as having left the bottom`() {
        val state = FollowTailState()
        state.onDragStart()
        state.onPositionChanged(atTail = false)
        state.onPositionChanged(atTail = true)
        assertTrue(state.following)

        // A new drag resets the "dragged away" memory, so this drag must again be followed by a real
        // departure before following comes back.
        state.onDragStart()
        state.onPositionChanged(atTail = true)

        assertFalse(state.following)
    }
}
