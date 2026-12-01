package com.termux.app.ai

import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A transcript taller than the panel must end up showing its tail while a turn is running.
 *
 * This is the "it does not follow the tail at all" half of the report, checked against the panel's real
 * `LazyListState` rather than against arithmetic or pixels. The previous round of tests asserted on
 * both of those and passed while the panel was visibly broken on a device.
 *
 * One test per class: see [PanelScrollHarness] for why Robolectric cannot mount two panels in one JVM.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AiPanelFollowsTailTest {

    @Test
    fun `following reaches the end of a long transcript`() {
        val harness = PanelScrollHarness()

        harness.apply(harness.streamingMessages(60))
        harness.assertOverflows()

        val listState = harness.requireListState()

        // Reaching the tail is the observable outcome: nothing remains to scroll forward, and the list
        // is no longer sitting at its first item. A pinned-at-top list fails both.
        assertTrue(
            "Following must reach the end of the transcript; index=${listState.firstVisibleItemIndex} " +
                "offset=${listState.firstVisibleItemScrollOffset} canScrollForward=${listState.canScrollForward}",
            !listState.canScrollForward,
        )
        assertTrue(
            "The transcript must not be pinned at its first item while following; " +
                "index=${listState.firstVisibleItemIndex}",
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0,
        )
    }
}
