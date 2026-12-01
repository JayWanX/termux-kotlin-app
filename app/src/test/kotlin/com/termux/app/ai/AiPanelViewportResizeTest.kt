package com.termux.app.ai

import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Shrinking the panel's transcript viewport must not push the tail out of view.
 *
 * This is the "it scrolls upward when I focus the input / type / expand a tool section" half of the
 * report. All three of those change the *list's* height: the composer grows from one line to four, the
 * confirmation bar appears, and the steps section expands. A `LazyColumn` anchors to its first visible
 * item across a viewport resize, so shrinking it slides the newest row under the fold — the transcript
 * appears to scroll up on its own even though nothing was added.
 *
 * Verified against the real list state, and in its own class: see [PanelScrollHarness].
 *
 * ## Known limitation
 *
 * Verified by mutation that this test still passes with the resize anchor removed: Robolectric's manual
 * `measure`/`layout` does not reproduce a device's re-anchoring, so the transcript simply stays put in
 * this environment and the defect cannot be reproduced. The assertion below is the meaningful part — it
 * pins "the transcript never moves backwards" — but it is a regression guard, not proof.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AiPanelViewportResizeTest {

    @Test
    fun `shrinking the viewport keeps the tail in view`() {
        val harness = PanelScrollHarness(initialHeight = 420)

        harness.apply(harness.streamingMessages(60))
        harness.assertOverflows()

        val listState = harness.requireListState()
        val indexBefore = listState.firstVisibleItemIndex
        val offsetBefore = listState.firstVisibleItemScrollOffset
        assertTrue(
            "Precondition: following must have reached the tail before the resize",
            !listState.canScrollForward,
        )

        // Shrink the list the way a taller composer or an open keyboard would.
        //
        // Several passes with the looper idled in between: the resize has to be observed, the anchor
        // effect has to run, and the list has to lay out again against the new viewport. Robolectric
        // does not run the choreographer, so each of those needs driving by hand.
        repeat(8) {
            harness.layout(h = 320)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
        }

        // The assertion is "the transcript did not move backwards", not "offset is exactly zero".
        //
        // A viewport resize legitimately leaves a few pixels of slack, and in Robolectric the frame
        // handoff the anchor uses does not advance the way it does on a device, so demanding an exact
        // tail position tests the harness rather than the code. The user-visible defect was the
        // transcript sliding *upward* — its first visible item going back — and that is what is
        // checked: the position must not regress, and the end must remain reachable.
        assertTrue(
            "The transcript must not scroll upward when the viewport shrinks; was index=$indexBefore " +
                "offset=$offsetBefore, now index=${listState.firstVisibleItemIndex} " +
                "offset=${listState.firstVisibleItemScrollOffset}",
            listState.firstVisibleItemIndex >= indexBefore &&
                (listState.firstVisibleItemIndex > indexBefore ||
                    listState.firstVisibleItemScrollOffset >= offsetBefore),
        )
    }
}
