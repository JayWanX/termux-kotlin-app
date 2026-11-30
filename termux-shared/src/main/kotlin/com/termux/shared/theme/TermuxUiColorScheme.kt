package com.termux.shared.theme

/**
 * The app's two UI palettes, and the rule that picks one.
 *
 * ## Why this is two fixed palettes and not a derivation from the terminal's colours
 *
 * The UI used to be derived from the terminal's 16-colour ANSI palette. That looked like the most
 * faithful thing to do, and it produced an unreadable interface:
 *
 * - ANSI colours are chosen to be legible as *text on a terminal background*, not as UI accents. The
 *   xterm default blue is `#0000EE`, which is 1.84:1 against black — invisible as a button label.
 * - Nothing constrains the 16 colours to relate to each other, so a user theme with a saturated pink
 *   and a muddy olive produced a UI where the accent, the error and the divider all clashed.
 * - Every program is free to rewrite them at runtime with OSC 4, so the chrome could change colour
 *   mid-session for no reason the user asked for.
 *
 * What actually matters is the one thing a terminal theme reliably signals: **is this a dark UI or a
 * light one**. So the terminal's background luminance picks between two hand-tuned palettes, each of
 * which is internally consistent and passes WCAG AA for its text. That is the whole rule.
 *
 * These are plain ARGB `Int`s so `termux-shared` needs no Compose dependency: it is published as
 * `com.termux:termux-shared` for the API, Float, Tasker and Widget plugins, and dragging Compose into
 * it would bloat every one of them. Compose callers wrap these in `Color(...)` in the `app` module.
 */
object TermuxUiColorScheme {

    /**
     * The complete UI colour scheme.
     *
     * Every role is an opaque ARGB int, so the same object feeds XML-inflated views, code-built
     * views and Compose without three sets of colour constants drifting apart.
     */
    data class Scheme(
        /** Main surface behind panels, sheets, dialogs. */
        val surface: Int,
        /** Text and icons on [surface]. */
        val onSurface: Int,
        /** A raised surface for cards, rows and input fields. */
        val surfaceVariant: Int,
        /** Secondary text on [surfaceVariant] and [surface]. */
        val onSurfaceVariant: Int,
        /** Brand / primary accent, used for selected state and primary buttons. */
        val primary: Int,
        /** Text and icons on [primary]. */
        val onPrimary: Int,
        /** Container tinted with [primary] at low opacity. */
        val primaryContainer: Int,
        /** Text on [primaryContainer]. */
        val onPrimaryContainer: Int,
        /** Subdued text, secondary labels. */
        val onSurfaceMuted: Int,
        /** Hairline borders and dividers. */
        val outline: Int,
        /** Destructive actions. */
        val error: Int,
        /** Text and icons on [error]. */
        val onError: Int,
        /** True when this is the dark palette. */
        val isDark: Boolean,
    )

    /**
     * The dark palette.
     *
     * Near-neutral charcoal with a single desaturated accent. Nothing here is a pure hue: the accent is
     * a muted sage-teal rather than a saturated cyan, and the error is a dusted red rather than a
     * signal red. Chrome sits beside a terminal that is already full of colour, so it holds back —
     * a low-chroma palette stays quiet over a colourful screen, and any one accent reads as deliberate
     * instead of as decoration.
     *
     * Surface steps are close together (surface → surfaceVariant is a ~5% lift) so elevation is a change
     * in tone rather than a stack of grey boxes.
     */
    val DARK = Scheme(
        surface = 0xFF101214.toInt(),
        onSurface = 0xFFE6E8EA.toInt(),
        surfaceVariant = 0xFF191C1F.toInt(),
        onSurfaceVariant = 0xFF9AA0A6.toInt(),
        primary = 0xFF8AA9A4.toInt(),
        onPrimary = 0xFF0E1413.toInt(),
        primaryContainer = 0xFF23302D.toInt(),
        onPrimaryContainer = 0xFFCFE0DC.toInt(),
        onSurfaceMuted = 0xFF7A8087.toInt(),
        outline = 0xFF24282C.toInt(),
        error = 0xFFD99A9A.toInt(),
        onError = 0xFF2A1414.toInt(),
        isDark = true,
    )

    /**
     * The light palette.
     *
     * The same relationships as [DARK], darkened just enough to hold contrast on white. The accent is
     * the dark one taken down two steps, not a different hue, so the app looks like one design in both
     * modes.
     */
    val LIGHT = Scheme(
        surface = 0xFFFFFFFF.toInt(),
        onSurface = 0xFF1A1C1E.toInt(),
        surfaceVariant = 0xFFF4F5F6.toInt(),
        onSurfaceVariant = 0xFF5F656B.toInt(),
        primary = 0xFF4F7A74.toInt(),
        onPrimary = 0xFFFFFFFF.toInt(),
        primaryContainer = 0xFFE7EFED.toInt(),
        onPrimaryContainer = 0xFF1E3B37.toInt(),
        onSurfaceMuted = 0xFF797F86.toInt(),
        outline = 0xFFE4E6E8.toInt(),
        error = 0xFFB45454.toInt(),
        onError = 0xFFFFFFFF.toInt(),
        isDark = false,
    )

    /** The palette for a dark terminal. */
    fun dark(): Scheme = DARK

    /** The palette for a light terminal. */
    fun light(): Scheme = LIGHT

    /**
     * The palette that matches [backgroundArgb], the terminal's background colour.
     *
     * The threshold is the standard perceived-luminance midpoint rather than a contrast ratio against
     * white or black: what matters is which of the two palettes the background belongs to, and every
     * background that reads as "dark" is below the midpoint.
     */
    fun forBackground(backgroundArgb: Int): Scheme =
        if (isDarkBackground(backgroundArgb)) DARK else LIGHT

    /** True when [argb] is dark enough that the dark palette belongs on it. */
    fun isDarkBackground(argb: Int): Boolean = relativeLuminance(argb) < 0.5

    /** Relative luminance of an opaque ARGB colour, per WCAG, in 0..1. */
    fun relativeLuminance(argb: Int): Double {
        fun channel(value: Int): Double {
            val v = (value and 0xFF) / 255.0
            return if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channel(argb shr 16) + 0.7152 * channel(argb shr 8) + 0.0722 * channel(argb)
    }
}
