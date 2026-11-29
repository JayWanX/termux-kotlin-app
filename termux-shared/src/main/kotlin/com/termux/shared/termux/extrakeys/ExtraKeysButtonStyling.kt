package com.termux.shared.termux.extrakeys

/**
 * The numbers behind an extra-keys button's pressed appearance, with no Android dependencies.
 *
 * Kept apart from [ExtraKeysView] on purpose: that class extends `GridLayout`, so nothing inside it can be
 * loaded by a plain JVM test, and the arithmetic below is exactly the part worth pinning. A pressed key
 * that is too dark to notice, or bright enough to wash out its own label, is a colour bug that no amount
 * of view-level assertion catches — but a ratio does.
 */
object ExtraKeysButtonStyling {

    /** Corner radius of the pressed fill, in dp. */
    const val CORNER_RADIUS_DP = 8f

    /** Minimum height of a button in the row, in dp. A touch target shorter than this is cramped. */
    const val BUTTON_MIN_HEIGHT_DP = 40f

    /**
     * Gap left between the pressed fill and the cell edge, in dp.
     *
     * The row is a grid of edge-to-edge cells, so without an inset two neighbouring keys paint one
     * continuous bar while the finger slides across them, which reads as a selection rather than as a
     * press.
     */
    const val CELL_INSET_HORIZONTAL_DP = 0f

    /** Vertical inset, smaller than the horizontal so the fill still reads as a key cap. */
    const val CELL_INSET_VERTICAL_DP = 0f

    /**
     * Opacity of the pressed fill, as a percentage.
     *
     * Below 100 so the label stays the brightest thing in the button. The value this replaces was an
     * opaque `grey_500` (#9E9E9E) behind white text: 2.7:1, under the threshold where the label is
     * readable at all, which is why pressing a key looked like the key had switched off.
     */
    const val PRESSED_FILL_ALPHA = 70

    /**
     * The ripple, as a light overlay on the fill rather than a second copy of the pressed colour: the fill
     * already carries that colour, so another copy under it would read as the key sinking rather than
     * lighting up.
     */
    const val RIPPLE_COLOR = 0x30FFFFFF

    /**
     * Returns [color] with its alpha channel set to [percent] of full opacity, channels untouched.
     *
     * Computed against the int rather than through `android.graphics.Color.argb`, which would drag the
     * framework into anything that calls this.
     */
    fun alphaOf(color: Int, percent: Int): Int =
        (color and 0x00FFFFFF) or ((255 * percent / 100) shl 24)

    /** The relative luminance of an opaque RGB triple, per WCAG. */
    fun luminance(color: Int): Double {
        fun channel(value: Int): Double {
            val v = value / 255.0
            return if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channel(color shr 16 and 0xFF) +
            0.7152 * channel(color shr 8 and 0xFF) +
            0.0722 * channel(color and 0xFF)
    }

    /** The WCAG contrast ratio between two opaque colours, from 1.0 to 21.0. */
    fun contrast(first: Int, second: Int): Double {
        val high = maxOf(luminance(first), luminance(second))
        val low = minOf(luminance(first), luminance(second))
        return (high + 0.05) / (low + 0.05)
    }

    /**
     * The opaque colour a translucent [color] over [background] is equivalent to.
     *
     * Used for the swipe-up popup, which is a floating window and cannot composite against the row's
     * background the way a pressed key does. Reaching for the same appearance it has in the row means
     * mixing against the same black the row is drawn on, rather than shipping the unmixed colour — which
     * is lighter than the row and would put the label back under 4:1.
     */
    fun overBlack(color: Int, percent: Int): Int = blend(color, 0x000000, percent)

    /** Composites [foreground] over [background] at [percent] opacity, both opaque. */
    fun blend(foreground: Int, background: Int, percent: Int): Int {
        val a = percent / 100.0
        fun channel(shift: Int): Int = Math.round(
            (background shr shift and 0xFF) * (1 - a) + (foreground shr shift and 0xFF) * a,
        ).toInt()
        return (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }
}
