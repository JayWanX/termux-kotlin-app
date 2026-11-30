package com.termux.app.terminal

import com.termux.shared.theme.TermuxUiColorScheme

/**
 * The colours of the two composers, derived from the palette rather than copied.
 *
 * The assistant's composer is drawn in Compose and the terminal's is drawn from XML colours resolved
 * by [com.termux.app.terminal.io.ToolbarComposerStyle], so nothing in the build connects the two. They
 * were matched by hand before, and matching by hand is what let them drift apart in the first place:
 * a border at "35% of onSurfaceVariant" was typed into `colors.xml` as a pre-composited literal and
 * into Kotlin as an alpha, and the two agreed only until someone retuned the palette.
 *
 * Deriving both from this object removes the chance. `ComposerPaletteParityTest` then asserts that the
 * XML literals equal what these functions return, exactly, so a palette change that forgets the
 * resources fails the build instead of shipping two different greys.
 *
 * Alpha cannot be used directly on the XML side — a `<stroke>` colour is composited by the drawable
 * against whatever is behind it, not against the fill — so [stroke] returns an opaque blend.
 */
object ComposerTint {

    /** How much of `onSurfaceVariant` is mixed into the fill to make the border. */
    const val STROKE_MIX = 0.35f

    /** Field fill: the palette's raised surface, so a field reads as raised in both variants. */
    fun fill(palette: TermuxUiColorScheme.Scheme): Int = palette.surfaceVariant

    /**
     * Field border.
     *
     * Lifted off the fill rather than taken from `outline`. An `outline` border sits within a couple of
     * percent of `surfaceVariant` on both palettes, which is the defect that made the assistant's field
     * look like a floating caret with no box around it.
     */
    fun stroke(palette: TermuxUiColorScheme.Scheme): Int =
        TerminalPalette.mix(palette.surfaceVariant, palette.onSurfaceVariant, STROKE_MIX)

    /** Text typed into the field. */
    fun text(palette: TermuxUiColorScheme.Scheme): Int = palette.onSurface

    /** The placeholder. */
    fun hint(palette: TermuxUiColorScheme.Scheme): Int = palette.onSurfaceVariant

    /** The caret. */
    fun cursor(palette: TermuxUiColorScheme.Scheme): Int = palette.primary

    /**
     * How much of the accent the focused border carries.
     *
     * The same value the session panel's "New session" button uses for its outline, so "this control
     * has focus" and "this control is a button" are said in the same voice rather than in two
     * different strengths of the same colour.
     */
    const val FOCUS_STROKE_MIX = 0.55f

    /**
     * Field border while the field has focus.
     *
     * Returned pre-composited over [fill] rather than as `primary` with alpha: the XML side draws its
     * border as an opaque colour (a `<stroke>` cannot composite against the fill beneath it), and
     * alpha-over-fill is exactly what this blend produces, so the two composers agree to the byte.
     */
    fun focusStroke(palette: TermuxUiColorScheme.Scheme): Int =
        TerminalPalette.mix(palette.surfaceVariant, palette.primary, FOCUS_STROKE_MIX)

    /** Fill of the circular send button while it can be pressed. */
    fun sendFill(palette: TermuxUiColorScheme.Scheme): Int = palette.primary

    /** Glyph on the send button while it can be pressed. */
    fun sendGlyph(palette: TermuxUiColorScheme.Scheme): Int = palette.onPrimary

    /**
     * Fill of the send button while it cannot be pressed.
     *
     * Not the accent dimmed: a translucent accent over a dark panel still reads as an active button
     * that happens to look faint, and the user presses it and nothing happens. A surface-toned disc is
     * unmistakably inert, and it is the same disc in both composers.
     */
    fun sendFillDisabled(palette: TermuxUiColorScheme.Scheme): Int =
        TerminalPalette.mix(palette.surfaceVariant, palette.onSurfaceVariant, 0.12f)

    /** Glyph on the disabled send button. */
    fun sendGlyphDisabled(palette: TermuxUiColorScheme.Scheme): Int = palette.onSurfaceMuted
}
