package com.termux.app.terminal

/**
 * Header, divider and footer metrics shared by both side panels.
 *
 * The session list and the assistant are the same kind of object — a sheet that slides over the
 * terminal — and they can be open at the same time, so a difference in their chrome is read as a bug
 * rather than as a design choice. Before this, the two headers disagreed on everything that can
 * disagree: the title was 16sp bold on the left and 14sp medium on the right, the close button was
 * 34dp with a 22dp glyph versus 30dp with a 17dp glyph, and only one of them drew a rule under the
 * title.
 *
 * One set of numbers, read by [SessionListPanelView] (built in code) and by
 * [com.termux.app.ai.AiPanel] (built in Compose). Neither can drift without the other, because
 * there is nothing to drift *to*.
 *
 * Only metrics live here. Colours come from the palette and are pinned separately by the parity
 * tests; mixing the two would mean this file has to know which of the two panels is asking.
 */
object PanelChrome {

    /** Fixed header height, so both headers occupy the same band on screen. */
    const val HEADER_HEIGHT_DP = 56f

    /** Left inset of the title, measured from the sheet's own edge. */
    const val HEADER_START_PADDING_DP = 14f

    /**
     * Right inset of the close button.
     *
     * Smaller than the left inset because the button brings its own internal padding: matching the
     * two numerically would leave the glyph visibly further in than the title's first character.
     */
    const val HEADER_END_PADDING_DP = 6f

    /** Title size. One value for both panels. */
    const val TITLE_SIZE_SP = 15f

    /** Secondary line size, for any supporting text a header may carry. */
    const val SUBTITLE_SIZE_SP = 12f

    /** Touch target of the close button. */
    const val CLOSE_BUTTON_DP = 32f

    /** Drawn size of the close glyph inside that target. */
    const val CLOSE_GLYPH_DP = 18f

    /**
     * Header width below which the assistant drops its title and shows only its controls.
     *
     * The panel is 36% of the screen, so a 411dp phone leaves ~128dp for header content. The title alone is
     * ~66dp and two 32dp buttons are 64dp — more than fits, and a title squeezed to "Ass…" costs more
     * meaning than it adds. Above this width there is room for both.
     */
    const val TITLE_VISIBLE_MIN_WIDTH_DP = 200f

    /** Thickness of the rule under the header. */
    const val DIVIDER_HEIGHT_DP = 1f

    /**
     * Gap between the header rule and the panel's body.
     *
     * Shared so the two panels open with the same breathing room under their titles: the assistant's
     * transcript and the session list both start this far below the rule.
     */
    const val BODY_PADDING_DP = 10f

    /** Outer inset of the footer row, on all four sides. */
    const val FOOTER_PADDING_DP = 8f

    /** Minimum height of the footer's primary control, matching the composer field. */
    const val FOOTER_CONTROL_HEIGHT_DP = ComposerSpec.FIELD_MIN_HEIGHT_DP
}
