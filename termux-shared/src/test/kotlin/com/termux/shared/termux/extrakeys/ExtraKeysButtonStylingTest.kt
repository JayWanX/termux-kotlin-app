package com.termux.shared.termux.extrakeys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for the pressed appearance of an extra-keys button.
 *
 * These are the assertions that matter and the ones a view test cannot make: whether a press is visible
 * against the row's black background, and whether the label survives it. The design this replaces filled
 * the key with opaque `grey_500` (#9E9E9E), which is lighter than the white label printed on it, so the key
 * looked *less* lit while it was being pressed. The arithmetic below is what the change is actually for,
 * which is why it lives in an object with no Android dependencies rather than inside the view — a class
 * extending `GridLayout` cannot be loaded by a plain JVM test at all.
 */
class ExtraKeysButtonStylingTest {

    private val black = 0x000000
    private val white = 0xFFFFFF
    private val pressed = 0x7A858C
    private val oldGrey = 0x9E9E9E

    /** What the fill actually looks like once composited over the row's black background. */
    private fun composited(color: Int): Int =
        ExtraKeysButtonStyling.blend(color, black, ExtraKeysButtonStyling.PRESSED_FILL_ALPHA)

    // ---- alpha arithmetic

    @Test
    fun `alphaOf leaves the colour channels untouched`() {
        assertEquals(0x7A858C, ExtraKeysButtonStyling.alphaOf(0x7A858C, 70) and 0x00FFFFFF)
    }

    @Test
    fun `alphaOf scales the percent onto the alpha byte`() {
        assertEquals(255, ExtraKeysButtonStyling.alphaOf(0, 100) ushr 24)
        assertEquals(178, ExtraKeysButtonStyling.alphaOf(0, 70) ushr 24)
        assertEquals(0, ExtraKeysButtonStyling.alphaOf(0x030405, 0) ushr 24)
    }

    @Test
    fun `a full percent leaves the colour opaque`() {
        assertEquals(0xFF7A858C.toInt(), ExtraKeysButtonStyling.alphaOf(0x7A858C, 100))
    }

    // ---- the two properties the design rests on

    @Test
    fun `a pressed key is clearly distinguishable from an idle one`() {
        // WCAG 2.2 asks 3:1 for an indicator whose only job is to show state.
        val ratio = ExtraKeysButtonStyling.contrast(composited(pressed), black)
        assertTrue("pressed vs idle was $ratio", ratio >= 3.0)
    }

    @Test
    fun `the label stays readable while pressed`() {
        // The failure being prevented: the old opaque fill sat at 2.7:1 against white, so the label went
        // out at exactly the moment the user needed to know which key was lit.
        val ratio = ExtraKeysButtonStyling.contrast(composited(pressed), white)
        assertTrue("white label on pressed was $ratio", ratio >= 4.5)
    }

    @Test
    fun `the old opaque fill is the failure this replaces`() {
        // Pinned so the number cannot be quietly reintroduced by a theme edit.
        assertTrue(
            "grey_500 against white was fine, which would make the change pointless",
            ExtraKeysButtonStyling.contrast(oldGrey, white) < 3.0,
        )
    }

    /**
     * The ripple's opacity as [ExtraKeysButtonStyling.blend] wants it.
     *
     * `blend` takes a percent while the ripple is stated as an alpha byte, and conflating the two is not a
     * hypothetical mistake: 0x30 read as 30% is nearly twice the strength the platform will actually draw.
     */
    private val ripplePercent: Int
        get() = (ExtraKeysButtonStyling.RIPPLE_COLOR ushr 24) * 100 / 255

    @Test
    fun `the ripple brightens the fill rather than darkening it`() {
        val fill = composited(pressed)
        val overFill = ExtraKeysButtonStyling.blend(
            ExtraKeysButtonStyling.RIPPLE_COLOR and 0xFFFFFF,
            fill,
            ripplePercent,
        )
        assertTrue(
            "the ripple darkened the key",
            ExtraKeysButtonStyling.luminance(overFill) > ExtraKeysButtonStyling.luminance(fill),
        )
        // And it must not outshine the label, or the press again hides which key is which.
        assertTrue(
            "the ripple washed out the label",
            ExtraKeysButtonStyling.contrast(overFill, white) >= 3.0,
        )
    }

    @Test
    fun `the pressed fill is translucent`() {
        // The whole point: the row's own colour has to remain visible under it.
        assertTrue(ExtraKeysButtonStyling.PRESSED_FILL_ALPHA in 1..99)
    }

    // ---- the popup's equivalent opaque colour

    @Test
    fun `the opaque equivalent is the colour the fill actually shows in the row`() {
        // The popup is a floating window with nothing to composite against, so it uses the opaque colour
        // that a translucent fill produces over the row's black. If these drift apart, the popup stops
        // looking like the key it previews.
        val inRow = composited(pressed)
        val opaque = ExtraKeysButtonStyling.overBlack(pressed, ExtraKeysButtonStyling.PRESSED_FILL_ALPHA)
        assertEquals(inRow, opaque)
    }

    @Test
    fun `the opaque equivalent keeps the label legible`() {
        // The row's fill is translucent on purpose, and that is exactly why the popup cannot just use the
        // raw colour: over a light terminal theme it would leave the label under the readable threshold.
        val opaque = ExtraKeysButtonStyling.overBlack(pressed, ExtraKeysButtonStyling.PRESSED_FILL_ALPHA)
        assertTrue(
            "the popup label was at ${ExtraKeysButtonStyling.contrast(opaque, white)}1",
            ExtraKeysButtonStyling.contrast(opaque, white) >= 4.5,
        )
    }

    // ---- geometry

    @Test
    fun `the fill is inset on both axes and more so horizontally`() {
        // Neighbouring cells share an edge, so the horizontal gap is what stops two keys merging into one
        // bar while the finger slides across them.
        assertTrue(ExtraKeysButtonStyling.CELL_INSET_HORIZONTAL_DP > 0f)
        assertTrue(ExtraKeysButtonStyling.CELL_INSET_VERTICAL_DP > 0f)
        assertTrue(
            ExtraKeysButtonStyling.CELL_INSET_HORIZONTAL_DP >= ExtraKeysButtonStyling.CELL_INSET_VERTICAL_DP,
        )
    }

    @Test
    fun `the corner radius reads as a key cap and not as a pill`() {
        assertTrue(ExtraKeysButtonStyling.CORNER_RADIUS_DP in 4f..12f)
    }
}
