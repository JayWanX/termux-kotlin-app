package com.termux.app.ai

import androidx.compose.foundation.lazy.LazyListState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests the rule that decides when the transcript is showing its live edge.
 *
 * The panel's list is laid out bottom-up, so index 0 is the newest message and "at the live edge" is
 * exactly `index == 0 && offset == 0`. That exactness is the point of the refactor: the previous
 * version measured how far the tail overflowed the viewport and scrolled by that many pixels, with an
 * 8px tolerance for deciding whether the user had scrolled away. Both pieces of arithmetic were places
 * to be wrong, and both were: a small upward nudge stayed inside the tolerance, so following never
 * disengaged and the next token pulled the transcript back down.
 *
 * `tailOverflowPx` and `isAtTail` are gone, and so are the tests that pinned their arithmetic. Testing
 * arithmetic that no longer exists is how the earlier round of fixes passed while the device stayed
 * broken.
 */
class AiPanelScrollTest {

    /**
     * A [LazyListState] positioned programmatically.
     *
     * `scrollToItem` is not usable here — it suspends — so the position is set through the same
     * observable properties the production rule reads.
     */
    private fun stateAt(index: Int, offset: Int = 0): LazyListState =
        LazyListState(firstVisibleItemIndex = index, firstVisibleItemScrollOffset = offset)

    @Test
    fun `a fresh list is at the live edge`() {
        assertTrue(isAtLiveEdge(stateAt(index = 0)))
    }

    @Test
    fun `index zero with no offset is the live edge`() {
        assertTrue(isAtLiveEdge(stateAt(index = 0, offset = 0)))
    }

    @Test
    fun `any offset at index zero is off the live edge`() {
        // The case the old tolerance let through: scrolled up by less than the slack, so the list
        // still reported "at the tail" and following re-armed under the user's finger.
        assertFalse(isAtLiveEdge(stateAt(index = 0, offset = 1)))
    }

    @Test
    fun `being further up the transcript is off the live edge`() {
        assertFalse(isAtLiveEdge(stateAt(index = 3)))
    }

    @Test
    fun `scrolled deep into history is off the live edge`() {
        assertFalse(isAtLiveEdge(stateAt(index = 55, offset = 240)))
    }

    @Test
    fun `the signal changes when the transcript grows`() {
        // This is what makes the anchoring effect run for a streamed token. The effect is launched
        // once and observes, so a signal that does not change on growth would mean the panel never
        // followed at all.
        val before = FollowSignal(
            following = true,
            messageCount = 2,
            lastMessageTextLength = 10,
            stepsSignature = "0:false,0:false",
        )
        val after = before.copy(lastMessageTextLength = 11)

        assertTrue("Streaming must produce a new signal", before != after)
    }

    @Test
    fun `the signal changes when a tool section is expanded`() {
        // Expanding a section changes the transcript's height without changing any text, which was
        // the case the old content key missed entirely.
        val collapsed = FollowSignal(
            following = true,
            messageCount = 1,
            lastMessageTextLength = 10,
            stepsSignature = "2:false",
        )
        val expanded = collapsed.copy(stepsSignature = "2:true")

        assertTrue("Toggling steps must produce a new signal", collapsed != expanded)
    }

    @Test
    fun `no new signal is produced when nothing the panel renders has changed`() {
        // Equality is what keeps this off the hot path: an identical signal must not rescan, or the
        // effect would jump on every recomposition rather than on every token.
        val signal = FollowSignal(
            following = true,
            messageCount = 1,
            lastMessageTextLength = 10,
            stepsSignature = "0:false",
        )
        assertTrue("An identical signal must compare equal", signal == signal.copy())
    }
}
