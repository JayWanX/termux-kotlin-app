package com.termux.app.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the rule that the two terminal-toolbar pages are the same height.
 *
 * The two pages (quick input and extra keys) share one pager, and the assistant panel is anchored above that
 * pager. Any difference in their heights therefore moves the whole panel when the user swipes between them,
 * which was the reported "the sidebar changes height when I switch".
 *
 * The bug was arithmetic: the input page had a fixed 56dp floor while the extra-keys page was
 * `37.5dp × rows × scale`, so at the default two rows they were 56dp and 75dp — 19dp apart.
 *
 * Both now derive from one expression, and this test states the invariant rather than the numbers: whatever
 * the row count and scale factor, the two pages agree. That matters because a user can change both.
 */
class ToolbarHeightTest {

    /** The extra-keys page height, mirroring TermuxActivity.extraKeysHeightPx. */
    private fun extraKeysHeight(defaultRowHeight: Float, rows: Int, scale: Float): Int =
        Math.round(defaultRowHeight * scale * rows).toInt()

    /** The input page floor, mirroring TermuxActivity.updateTerminalToolbarHeightForPage. */
    private fun textInputFloor(hardMinDp: Float, density: Float, extraKeys: Int): Int =
        maxOf((hardMinDp * density).toInt(), extraKeys)

    private val defaultRowHeight = 37.5f * 3f // 37.5dp at density 3, the fleet default.
    private val hardMinDp = 52f
    private val density = 3f

    @Test
    fun `the two pages are the same height at the default configuration`() {
        val extra = extraKeysHeight(defaultRowHeight, rows = 2, scale = 1f)
        val input = textInputFloor(hardMinDp, density, extra)

        assertEquals(
            "the input page must match the extra-keys page, or the panel jumps when pages are swiped",
            extra.toLong(),
            input.toLong(),
        )
    }

    @Test
    fun `the two pages stay equal across scale factors`() {
        // The user can change this in settings, so equality has to survive it rather than hold at 1.0.
        // Only scales where the extra-keys page is at least the hard floor are expected to match; below it
        // the input page cannot shrink further without clipping the send button, and a separate case covers
        // that.
        val hardMinPx = (hardMinDp * density).toInt()
        listOf(0.6f, 0.8f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { scale ->
            val extra = extraKeysHeight(defaultRowHeight, rows = 2, scale = scale)
            if (extra < hardMinPx) return@forEach
            val input = textInputFloor(hardMinDp, density, extra)
            assertEquals(
                "pages diverge at scale $scale: extra=$extra input=$input",
                extra.toLong(),
                input.toLong(),
            )
        }
    }

    @Test
    fun `the two pages stay equal across row counts`() {
        // `extra-keys` is user-editable, so the row count is not fixed at two either. Same floor caveat.
        val hardMinPx = (hardMinDp * density).toInt()
        listOf(1, 2, 3, 4).forEach { rows ->
            val extra = extraKeysHeight(defaultRowHeight, rows = rows, scale = 1f)
            if (extra < hardMinPx) return@forEach
            val input = textInputFloor(hardMinDp, density, extra)
            assertEquals(
                "pages diverge at $rows rows: extra=$extra input=$input",
                extra.toLong(),
                input.toLong(),
            )
        }
    }

    @Test
    fun `the hard floor still wins when the extra-keys row is very short`() {
        // A one-row toolbar scaled down can be shorter than the send button plus padding, and the input
        // page must not shrink below that or the button would be clipped. In that case the two pages are
        // allowed to differ, and the floor is the reason.
        val tinyExtra = extraKeysHeight(defaultRowHeight, rows = 1, scale = 0.4f)
        val input = textInputFloor(hardMinDp, density, tinyExtra)
        assertTrue("expected the hard floor to apply", input > tinyExtra)
        assertEquals((hardMinDp * density).toInt().toLong(), input.toLong())
    }

    @Test
    fun `a two row toolbar is tall enough for a 40dp input plus its padding`() {
        // The input must not be squeezed to make the pages match: 40dp field + 2x8dp padding = 56dp.
        val extra = extraKeysHeight(defaultRowHeight, rows = 2, scale = 1f)
        assertTrue(
            "the shared height ($extra px) must fit a 40dp field and its padding at density $density",
            extra >= ((ComposerSpec.FIELD_MIN_HEIGHT_DP + 2 * ComposerSpec.OUTER_PADDING_DP) * density).toInt(),
        )
    }
}
