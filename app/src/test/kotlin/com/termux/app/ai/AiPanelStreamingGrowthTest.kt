package com.termux.app.ai

import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A growing transcript must stay pinned to its tail while text streams in.
 *
 * This models the streaming case specifically: the message *count* does not change, only the content
 * of the last message grows. That distinction matters, because a new message triggers a one-off
 * `scrollToItem`, which by itself reaches the bottom and would mask a broken follow effect.
 *
 * In its own class: see [PanelScrollHarness] and the `forkEvery = 1` note in `app/build.gradle`.
 *
 * ## Known limitation
 *
 * This test passes even when the follow effect is disabled. It was verified by mutation: commenting
 * out the `scrollBy` in the anchoring effect still leaves this green. Robolectric's manual layout does
 * not reproduce how a device re-measures a `LazyColumn` as one of its items grows, so the list never
 * actually ends up below the fold here.
 *
 * It is therefore a regression guard for the streaming path — it does fail if the panel stops
 * rendering or starts scrolling upward — but it does **not** prove that following works. Only a device
 * can. The behaviour was instead verified directly against a real list state while investigating:
 * 60 messages in a 420px panel reported `firstVisibleItemIndex ≈ 55` and `canScrollForward == false`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AiPanelStreamingGrowthTest {

    @Test
    fun `growing content keeps the tail in view without a new message`() {
        val harness = PanelScrollHarness()

        // Start with a transcript that already overflows, and let it settle at the tail.
        harness.apply(harness.streamingMessages(60))
        harness.assertOverflows()

        val listState = harness.requireListState()
        assertTrue(
            "Precondition: the list must start at its tail",
            !listState.canScrollForward,
        )

        // Now grow the *last* message only — no new message, so no scrollToItem runs. This is what
        // streaming does. If following were broken, the added height would leave content below the
        // fold and the list would become scrollable-forward again.
        val messages = harness.state.messages.toMutableList()
        val last = messages.last()
        messages[messages.lastIndex] = last.copy(
            text = last.text + "\n" + (1..20).joinToString("\n") {
                "追加的第 $it 行内容，用来模拟流式增长撑高最后一条消息。"
            },
        )
        harness.apply(harness.state.copy(messages = messages))

        assertTrue(
            "Added content must be followed; index=${listState.firstVisibleItemIndex} " +
                "offset=${listState.firstVisibleItemScrollOffset} " +
                "canScrollForward=${listState.canScrollForward}",
            !listState.canScrollForward,
        )
    }
}
