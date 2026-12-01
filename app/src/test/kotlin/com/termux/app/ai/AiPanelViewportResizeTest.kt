package com.termux.app.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Shrinking the panel's transcript viewport must not push the tail out of view.
 *
 * This is the "it scrolls upward when I focus the input / type / expand a tool section" half of the
 * report. All three change the *list's* height: the composer grows from one line to four, the keyboard
 * opens, the confirmation bar appears, and a steps section expands.
 *
 * A top-down `LazyColumn` anchors to its first visible item across a viewport resize, so shrinking the
 * viewport slides the newest row under the fold. The bottom-up layout is what fixes that structurally:
 * the anchor is the *newest* message, so the shrinking edge and the moving edge are the same one, and
 * the content the user is reading cannot be taken away from them.
 *
 * Verified against the real list state, and in its own class: see [PanelScrollHarness].
 *
 * ## Known limitation
 *
 * Robolectric's manual `measure`/`layout` does not reproduce a device's re-anchoring, so this cannot
 * demonstrate the fix the way a device would. It pins the meaningful invariant — the transcript never
 * moves backwards off its live edge — and it is a regression guard, not proof. What it *does* prove is
 * that the resize anchor is no longer needed at all: there is no viewport-height effect left to fight
 * with, because the layout does the work.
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
            "Precondition: following must have reached the live edge before the resize",
            isAtLiveEdge(listState),
        )

        // Shrink the list the way a taller composer or an open keyboard would.
        //
        // Several passes with the looper idled in between: the resize has to be observed, the anchor
        // has to run, and the list has to lay out again against the new viewport. Robolectric does not
        // run the choreographer, so each of those needs driving by hand.
        repeat(8) {
            harness.layout(h = 320)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
        }

        // The newest message must still be the anchored one, and the position must not have moved
        // backwards off it.
        assertEquals(
            "The newest message must still be the anchored one after the viewport shrinks; " +
                "was index=$indexBefore offset=$offsetBefore, " +
                "now index=${listState.firstVisibleItemIndex} " +
                "offset=${listState.firstVisibleItemScrollOffset}",
            0,
            listState.firstVisibleItemIndex,
        )
        assertTrue(
            "The transcript must not scroll away from its live edge when the viewport shrinks; " +
                "was offset=$offsetBefore, now offset=${listState.firstVisibleItemScrollOffset}",
            listState.firstVisibleItemScrollOffset <= offsetBefore,
        )
    }
}
