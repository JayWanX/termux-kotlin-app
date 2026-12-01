package com.termux.app.ai

import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A growing transcript must stay pinned to its live edge while text streams in.
 *
 * This models the streaming case specifically: the message *count* does not change, only the content
 * of the newest message grows.
 *
 * The layout is bottom-up, so the newest message is index 0 and is the list's anchor. Growth therefore
 * extends away from the anchor and the live edge cannot be lost — which is what makes the streaming
 * jitter go away structurally: nothing has to be scrolled per token, so nothing can be scrolled
 * partway and corrected on the next one.
 *
 * In its own class: see [PanelScrollHarness] and the `forkEvery = 1` note in `app/build.gradle`.
 *
 * ## Why the viewport is nudged
 *
 * Robolectric does not re-measure a `LazyColumn` item when only its content changes — measured
 * directly, the grown message still reported 54px after six layout passes. Changing the viewport
 * height forces the re-measure. That is a harness workaround, not part of the behaviour under test;
 * the assertions below then check that the item really did grow (so the test cannot pass vacuously)
 * and that the live edge survived the growth.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AiPanelStreamingGrowthTest {

    @Test
    fun `growing content keeps the tail in view without a new message`() {
        val harness = PanelScrollHarness()

        harness.apply(harness.streamingMessages(60))
        harness.assertOverflows()

        val listState = harness.requireListState()
        val sizeBefore = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 0
        assertTrue("Precondition: the newest message must have been measured", sizeBefore > 0)
        assertTrue(
            "Precondition: the list must start at its live edge; " +
                "index=${listState.firstVisibleItemIndex} " +
                "offset=${listState.firstVisibleItemScrollOffset}",
            isAtLiveEdge(listState),
        )

        // Grow the *last* message only — no new message, so no scrollToItem runs. This is what
        // streaming does. In a bottom-up list that message is index 0, so its growth pushes content
        // further from the anchor and the live edge stays put.
        val messages = harness.state.messages.toMutableList()
        val last = messages.last()
        messages[messages.lastIndex] = last.copy(
            text = last.text + "\n" + (1..20).joinToString("\n") {
                "追加的第 $it 行内容，用来模拟流式增长撑高最后一条消息。"
            },
        )
        harness.state = harness.state.copy(messages = messages)

        // Force the re-measure Robolectric would otherwise skip. See the class note.
        repeat(4) {
            harness.layout(h = 419)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            harness.layout(h = 420)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
        }

        val sizeAfter = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 0
        assertTrue(
            "The newest message must actually have grown for this test to mean anything; " +
                "was ${sizeBefore}px, now ${sizeAfter}px",
            sizeAfter > sizeBefore,
        )
        assertTrue(
            "Growth must not move the transcript off its live edge; " +
                "index=${listState.firstVisibleItemIndex} " +
                "offset=${listState.firstVisibleItemScrollOffset}",
            isAtLiveEdge(listState),
        )
    }
}
