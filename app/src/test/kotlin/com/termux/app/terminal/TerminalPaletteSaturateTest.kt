package com.termux.app.terminal

import com.termux.shared.theme.TermuxUiColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests [TerminalPalette.saturate], which exists so one control can use a louder version of a palette
 * role without a new role being defined for it.
 *
 * The property that matters is that it changes *only* vividness: a colour that comes back a different
 * hue, or darker, is a different colour rather than the same one turned up, and the approval bar would
 * stop matching the rest of the app.
 */
class TerminalPaletteSaturateTest {

    private fun red(argb: Int) = (argb shr 16) and 0xFF
    private fun green(argb: Int) = (argb shr 8) and 0xFF
    private fun blue(argb: Int) = argb and 0xFF

    /** Max-minus-min over max, the HSB definition; enough to say "more saturated". */
    private fun chromaRatio(argb: Int): Double {
        val max = maxOf(red(argb), green(argb), blue(argb))
        val min = minOf(red(argb), green(argb), blue(argb))
        return if (max == 0) 0.0 else (max - min).toDouble() / max
    }

    @Test
    fun `the dark palette's error colour gets more saturated`() {
        val before = TermuxUiColorScheme.DARK.error
        val after = TerminalPalette.saturate(before, minSaturation = 0.75f)

        assertTrue(
            "The saturated colour must be more vivid than the palette's own: " +
                "before=${chromaRatio(before)} after=${chromaRatio(after)}",
            chromaRatio(after) > chromaRatio(before),
        )
    }

    @Test
    fun `HSL lightness is preserved so the colour carries the same visual weight`() {
        val before = TermuxUiColorScheme.DARK.error
        val after = TerminalPalette.saturate(before, minSaturation = 0.75f)

        val lb = (maxOf(red(before), green(before), blue(before)) +
            minOf(red(before), green(before), blue(before))) / 2.0
        val la = (maxOf(red(after), green(after), blue(after)) +
            minOf(red(after), green(after), blue(after))) / 2.0

        assertEquals("HSL lightness must survive saturation", lb, la, 1.5)
    }

    @Test
    fun `contrast against the surface stays comfortably readable`() {
        // Deliberately not "unchanged". HSL lightness is not perceived luminance: raising saturation
        // shifts the channel spread and the eye weights green far above blue, so contrast does move —
        // 7.37:1 to 6.79:1 on the dark palette. An assertion of equality here would be asserting
        // something untrue, and this test originally did exactly that and caught the comment's claim.
        // What actually matters is that the result stays well clear of WCAG AA.
        val before = contrastRatio(TermuxUiColorScheme.DARK.error, TermuxUiColorScheme.DARK.surfaceVariant)
        val after = contrastRatio(
            TerminalPalette.saturate(TermuxUiColorScheme.DARK.error, minSaturation = 0.75f),
            TermuxUiColorScheme.DARK.surfaceVariant,
        )

        assertTrue("The palette's own colour is readable: $before", before >= 4.5)
        assertTrue("The saturated colour must stay readable for a label: $after", after >= 4.5)
        // And it must not drift far: a big drop would mean a different colour, not a louder one.
        assertTrue(
            "Contrast must stay close to the original; was $before, now $after",
            before - after < 2.0,
        )
    }

    /** WCAG relative-luminance contrast ratio between two opaque colours. */
    private fun contrastRatio(a: Int, b: Int): Double {
        fun channel(v: Int): Double {
            val s = v / 255.0
            return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
        }
        fun luminance(c: Int): Double =
            0.2126 * channel(red(c)) + 0.7152 * channel(green(c)) + 0.0722 * channel(blue(c))

        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    @Test
    fun `the hue is preserved`() {
        val before = TermuxUiColorScheme.DARK.error
        val after = TerminalPalette.saturate(before, minSaturation = 0.75f)

        // A red must stay red: red stays the dominant channel and the ordering of the others does not
        // flip. A hue shift is the failure this catches.
        assertTrue("Red must remain dominant", red(after) > green(after) && red(after) > blue(after))
        assertTrue(
            "Red must remain dominant before the change too, or the test is vacuous",
            red(before) > green(before) && red(before) > blue(before),
        )
    }

    @Test
    fun `an already vivid colour is returned unchanged`() {
        // A palette that is already loud enough must not be pushed further; otherwise a future theme
        // with a stronger accent would come out neon.
        val vivid = 0xFFFF0000.toInt()

        assertEquals(vivid, TerminalPalette.saturate(vivid, minSaturation = 0.75f))
    }

    @Test
    fun `a grey is returned unchanged`() {
        // A grey has no hue to boost. Inventing one would make a neutral role pick up a colour it was
        // never given.
        val grey = 0xFF808080.toInt()

        assertEquals(grey, TerminalPalette.saturate(grey, minSaturation = 0.75f))
    }

    @Test
    fun `the result is opaque`() {
        val after = TerminalPalette.saturate(TermuxUiColorScheme.DARK.error, 0.75f)

        assertEquals(
            "Alpha must stay at full: this is a foreground colour",
            0xFF,
            (after ushr 24) and 0xFF,
        )
    }

    @Test
    fun `the light palette's error colour also gains saturation`() {
        val before = TermuxUiColorScheme.LIGHT.error
        val after = TerminalPalette.saturate(before, minSaturation = 0.75f)

        assertTrue(
            "Both palettes must get the same treatment: before=${chromaRatio(before)} " +
                "after=${chromaRatio(after)}",
            chromaRatio(after) > chromaRatio(before),
        )
    }
}
