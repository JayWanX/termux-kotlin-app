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
}
