package com.termux.app.terminal

import com.termux.shared.theme.TermuxUiColorScheme
import com.termux.terminal.TextStyle

/**
 * Resolves which of the two UI palettes the chrome should use.
 *
 * The only thing taken from the terminal is whether its background is dark. Everything else is a
 * fixed, hand-tuned palette — see [TermuxUiColorScheme] for why deriving from the ANSI colours
 * produced an unreadable interface.
 *
 * The background has to come from the live emulator rather than the selected theme, because a
 * program can repaint the terminal's background at runtime with OSC 11, and a light-background program
 * running under a dark theme should flip the chrome to match what is actually on screen.
 */
object TerminalPalette {

    /**
     * Used before a session exists, or while the service is still binding.
     *
     * Dark rather than light: the screen this is on is a terminal that has not painted yet, which is
     * black, and a white flash on launch is the more jarring of the two mistakes.
     */
    val fallback: TermuxUiColorScheme.Scheme get() = TermuxUiColorScheme.DARK

    /** The dark palette, named for tests and callers that need it explicitly. */
    fun darkPalette(): TermuxUiColorScheme.Scheme = TermuxUiColorScheme.DARK

    /**
     * Resolves the palette from a live emulator's colour array.
     *
     * @param colors the emulator's `mColors.mCurrentColors`, with the background at
     *   [TextStyle.COLOR_INDEX_BACKGROUND].
     * @return the palette, or null when the array is too short to read (a torn-down emulator).
     */
    fun fromEmulatorColors(colors: IntArray?): TermuxUiColorScheme.Scheme? {
        if (colors == null || colors.size <= TextStyle.COLOR_INDEX_BACKGROUND) return null
        return TermuxUiColorScheme.forBackground(colors[TextStyle.COLOR_INDEX_BACKGROUND])
    }

    /** The palette for a stored theme's background, for screens with no live emulator. */
    fun fromBackground(background: Long): TermuxUiColorScheme.Scheme =
        TermuxUiColorScheme.forBackground(background.toInt())

    /** True when the palette is the dark one, which decides status-bar icon colour. */
    fun isDark(palette: TermuxUiColorScheme.Scheme): Boolean = palette.isDark

    /**
     * The dim behind a side sheet.
     *
     * Heavier on a light terminal: the same alpha reads much weaker over white than over black, so a
     * single value would either be invisible in one theme or a blackout in the other.
     */
    fun scrim(palette: TermuxUiColorScheme.Scheme): Int =
        if (palette.isDark) 0x66000000 else 0x33000000

    /** Adds [alpha] to an opaque colour, for layering surfaces. */
    fun withAlpha(argb: Int, alpha: Float): Int {
        val a = (alpha.coerceIn(0f, 1f) * 255).toInt()
        return (a shl 24) or (argb and 0x00FFFFFF)
    }

    /** Linear blend of two opaque colours, [amount] of [over] over [under]. */
    fun mix(under: Int, over: Int, amount: Float): Int {
        val a = amount.coerceIn(0f, 1f)
        fun channel(shift: Int): Int {
            val u = (under shr shift) and 0xFF
            val o = (over shr shift) and 0xFF
            return Math.round(u * (1 - a) + o * a)
        }
        return (0xFF shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    /**
     * The same colour at a higher saturation, keeping its hue and HSL lightness.
     *
     * For the one or two places that need a *louder* version of a palette role without a new role being
     * added for them. Hue and HSL lightness are held, so the result is recognisably the same colour and
     * carries the same visual weight: only the vividness moves. That is what "make the icon stand out a
     * little more" means, as opposed to "make the icon a different colour".
     *
     * Contrast is not exactly preserved, and the distinction is worth being precise about because it is
     * easy to assume otherwise: holding HSL lightness is not the same as holding perceived brightness.
     * Raising saturation at a fixed HSL lightness pushes the channels apart, and since the eye weights
     * green far more than blue, the perceived luminance shifts — measured on the dark palette's error
     * colour, contrast against `surfaceVariant` goes from 7.37:1 to 6.79:1. Both are well clear of WCAG
     * AA's 4.5:1, which is why this is acceptable here, but a caller on a tight-contrast background
     * should check the result rather than assume it is unchanged.
     *
     * Saturation already above [minSaturation] is left alone, so a palette that is already vivid is
     * never pushed further.
     */
    fun saturate(argb: Int, minSaturation: Float): Int {
        val target = minSaturation.coerceIn(0f, 1f)
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f

        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val lightness = (max + min) / 2f
        val delta = max - min
        // A grey has no hue to boost; returning it unchanged is better than inventing a colour.
        if (delta == 0f) return argb

        val current = delta / (1f - Math.abs(2f * lightness - 1f))
        if (current >= target) return argb

        val hue = when (max) {
            r -> ((g - b) / delta) % 6f
            g -> (b - r) / delta + 2f
            else -> (r - g) / delta + 4f
        } * 60f

        val c = (1f - Math.abs(2f * lightness - 1f)) * target
        val x = c * (1f - Math.abs((hue / 60f) % 2f - 1f))
        val m = lightness - c / 2f

        val (r2, g2, b2) = when {
            hue < 60f -> Triple(c, x, 0f)
            hue < 120f -> Triple(x, c, 0f)
            hue < 180f -> Triple(0f, c, x)
            hue < 240f -> Triple(0f, x, c)
            hue < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }

        fun channel(v: Float): Int = Math.round((v + m).coerceIn(0f, 1f) * 255f)
        return (0xFF shl 24) or (channel(r2) shl 16) or (channel(g2) shl 8) or channel(b2)
    }
}
