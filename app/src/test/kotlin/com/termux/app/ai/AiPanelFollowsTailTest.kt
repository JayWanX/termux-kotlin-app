package com.termux.app.ai

import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A transcript taller than the panel must end up showing its tail.
 *
 * Checked against the panel's real `LazyListState` rather than against arithmetic or pixels. That is
 * deliberate: the round of tests before this one asserted both of those and passed while the panel was
 * visibly broken on a device.
 *
 * The assertion changed with the layout. The list is now bottom-up, so the live edge is index 0 at
 * offset 0 rather than "the last index" — a top-down transcript and this one reach the same pixels by
 * different numbers, and asserting the old numbers here would now be asserting the wrong thing.
 *
 * One test per class: see [PanelScrollHarness] for why Robolectric cannot mount two panels in one JVM.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AiPanelFollowsTailTest {

    @Test
    fun `following reaches the live edge of a long transcript`() {
        val harness = PanelScrollHarness()

        harness.apply(harness.streamingMessages(60))
        harness.assertOverflows()

        val listState = harness.requireListState()

        assertTrue(
            "Following must leave the transcript at its live edge; " +
                "index=${listState.firstVisibleItemIndex} " +
                "offset=${listState.firstVisibleItemScrollOffset} " +
                "canScrollForward=${listState.canScrollForward} " +
                "canScrollBackward=${listState.canScrollBackward}",
            isAtLiveEdge(listState),
        )
        // `canScrollBackward` is the direction that matters in a reversed list, and it is the opposite
        // of what a top-down list would report. Index 0 is the newest message and sits at the anchor,
        // so the scroll range runs from there towards older content: nothing can be scrolled *past*
        // the newest message, which is exactly what this asserts. Verified against the real list state
        // — at the live edge it reports canScrollBackward=false and canScrollForward=true, and
        // asserting the reverse here would fail.
        assertTrue(
            "Nothing may lie past the newest message; " +
                "canScrollBackward=${listState.canScrollBackward}",
            !listState.canScrollBackward,
        )
    }
}
