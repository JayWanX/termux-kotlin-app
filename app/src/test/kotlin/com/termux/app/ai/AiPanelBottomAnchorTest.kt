package com.termux.app.ai

import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The transcript must be laid out bottom-up, with the newest message against the bottom of the panel.
 *
 * This is the structural half of the scroll fix, and the reason it needs its own test is that the
 * behaviour it protects is invisible to the assertions that were natural to write here. A transcript
 * that does not fill the panel reports index 0 at offset 0 whether it is packed to the top or to the
 * bottom, so the follow tests pass either way; this test was written only after measuring both layouts
 * and finding that the *packing* is what differs.
 *
 * Why the direction is load-bearing: a top-down list anchors to its first visible item, so anything
 * that shortens the viewport — a taller composer, the keyboard, an expanded tool section — slides the
 * newest text under the fold. That is the "it scrolls upward on its own" report. Bottom-up makes the
 * newest message the anchor, so those same events cannot move it. The user-visible order is unchanged:
 * the list is reversed at the data level, so the conversation still reads oldest-at-top.
 *
 * In its own class: see [PanelScrollHarness].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AiPanelBottomAnchorTest {

    @Test
    fun `a short transcript is packed against the bottom`() {
        val harness = PanelScrollHarness(panelWidth = 360, initialHeight = 420)

        // Few messages on purpose: a full transcript fills the viewport in either layout, and only a
        // short one leaves the slack that reveals which end the content is packed against.
        harness.apply(harness.streamingMessages(3, running = false))

        harness.assertPackedToBottom()

        val listState = harness.requireListState()
        assertTrue(
            "The newest message must be the anchored one; " +
                "index=${listState.firstVisibleItemIndex} " +
                "offset=${listState.firstVisibleItemScrollOffset}",
            isAtLiveEdge(listState),
        )
    }
}
