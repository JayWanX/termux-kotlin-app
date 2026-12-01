package com.termux.app.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests the decision that keeps a streaming reply's tail in view.
 *
 * This is the logic behind the "the panel keeps flickering while the model writes" report. The old
 * effect called `scrollToItem(lastIndex)`, which aligns the item's **top** with the viewport top; for a
 * reply taller than the panel that re-anchored the transcript to the start of the message on every
 * token, and the next token did it again.
 *
 * An earlier attempt to pin this with a screenshot comparison was worthless and was replaced by these
 * tests: it passed even with the bug reinstated, because `isStreaming` also switches the body from
 * Markdown to plain text, so the two renders differed in their *rendering*, not in their scroll
 * position. The scroll offset is arithmetic, so it is tested as arithmetic.
 */
class AiPanelScrollTest {

    /** A viewport 700px tall with no bottom padding, i.e. visible content ends at 700. */
    private fun overflow(offset: Int, size: Int, viewportEnd: Int = 700, padding: Int = 0) =
        tailOverflowPx(
            lastItemOffset = offset,
            lastItemSize = size,
            viewportEndOffset = viewportEnd,
            afterContentPadding = padding,
        )

    @Test
    fun `an item shorter than the viewport does not scroll`() {
        // Top at 100, 200 tall: its bottom at 300 is well above the fold at 700.
        assertTrue(overflow(offset = 100, size = 200) <= 0)
    }

    @Test
    fun `an item entirely visible does not scroll`() {
        // Bottom lands exactly on the fold: nothing to reveal.
        assertEquals(0, overflow(offset = 500, size = 200))
    }

    @Test
    fun `an item overflowing the viewport scrolls by exactly the overflow`() {
        // The reported case: a long reply starting above the fold and ending 300px below it.
        // Bottom is at 1000, the fold is at 700, so 300px must be scrolled to reach the tail.
        assertEquals(300, overflow(offset = 100, size = 900))
    }

    @Test
    fun `a reply several screens tall still scrolls only by its overflow`() {
        // 3000px tall item whose top is off-screen at -2000: bottom at 1000, so overflow is 300,
        // not the item's height. Using the height here would scroll the tail off the top.
        assertEquals(300, overflow(offset = -2000, size = 3000))
    }

    @Test
    fun `bottom padding is excluded from the visible area`() {
        // With 20px of after-content padding the fold is effectively at 680, so the overflow is 20 more.
        assertEquals(320, overflow(offset = 100, size = 900, padding = 20))
    }

    @Test
    fun `the newest text stays at the tail as the bubble grows`() {
        // Simulates three deltas of a streaming reply: each one lengthens the item, and the scroll
        // amount must track the growth rather than reverting to the item's top.
        val start = overflow(offset = 100, size = 900)
        val grew = overflow(offset = 100, size = 1000)
        val grewMore = overflow(offset = 100, size = 1100)

        assertEquals(300, start)
        assertEquals(400, grew)
        assertEquals(500, grewMore)
        assertTrue("Each delta must scroll further, never less", start < grew && grew < grewMore)
    }
}
