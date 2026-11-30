package com.termux.app.terminal

/**
 * Metrics for the two text composers on the terminal screen.
 *
 * There are two: the quick-input bar at the bottom of the terminal, and the assistant's input inside
 * its side panel. They are the same control — one writes a command to the shell, the other a question
 * to the model — and the user has asked for them to look identical, twice, because they did not.
 *
 * Colors already come from one palette (pinned by `ComposerPaletteParityTest`). This file pins the
 * geometry, which is the half that a colour test cannot see: the assistant's field was a Material
 * `OutlinedTextField` with a 56dp minimum while the terminal's was a 40dp `EditText`, so the two sat
 * at visibly different heights no matter how carefully the fills matched.
 *
 * The numbers are the terminal composer's, because it is the older control and the one whose size is
 * constrained by the extra-keys bar directly beneath it.
 */
object ComposerSpec {

    /** Height of a single-line field, including its own padding. */
    const val FIELD_MIN_HEIGHT_DP = 40f

    /** Height beyond which the field stops growing and scrolls instead. */
    const val FIELD_MAX_HEIGHT_DP = 96f

    /** One size for both fields, so the text inside them is the same size. */
    const val TEXT_SIZE_SP = 13f

    /** Corner radius of the field. */
    const val CORNER_RADIUS_DP = 10f

    /** Border thickness of the field. */
    const val STROKE_DP = 1f

    /** Horizontal padding inside the field. */
    const val PADDING_HORIZONTAL_DP = 12f

    /** Vertical padding inside the field. */
    const val PADDING_VERTICAL_DP = 10f

    /** Outer inset of the composer row. */
    const val OUTER_PADDING_DP = 8f

    /** Size of the circular send button. */
    const val SEND_SIZE_DP = 40f

    /** Drawn size of the send glyph. */
    const val SEND_GLYPH_DP = 18f

    /** Gap between the field and the send button. */
    const val SEND_GAP_DP = 6f

    /** Alpha applied to the glyph colour while the button is disabled. */
    const val DISABLED_GLYPH_ALPHA = 0.55f

    /**
     * Alpha applied to a whole disabled control.
     *
     * Used by the session panel's "New session" button at the session limit. Its children are tinted
     * separately, so this is a light overall fade rather than the only cue — 0.55 would read as a
     * different, lighter button rather than the same one switched off.
     */
    const val DISABLED_ALPHA = 0.75f
}
