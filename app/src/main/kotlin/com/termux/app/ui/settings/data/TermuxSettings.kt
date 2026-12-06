package com.termux.app.ui.settings.data

/**
 * Immutable snapshot of the terminal settings that actually take effect.
 *
 * The fields are exactly the ones with a consumer in the terminal, which is the property this type is
 * built around. It used to also carry line spacing, ligature and dynamic-colour values that no renderer
 * or screen ever read; those are gone, along with the switches that set them.
 *
 * Defaults match the terminal's own, not the settings screen's old guesses: `back-key` really does default
 * to `back` upstream and the toolbar really is shown. Mismatched defaults were the other half of the bug —
 * even once the values were wired, the first launch would have rewritten the user's configuration to
 * whatever this file happened to think.
 */
data class TermuxSettings(
    val fontSize: Int,
    val softKeyboardEnabled: Boolean,
    val keepScreenOn: Boolean,
    val toolbarVisible: Boolean,
    val cursorBlink: Boolean,
    val cursorStyle: CursorStyle,
    val bellEnabled: Boolean,
    val vibrateOnBell: Boolean,
    val backKeyBehavior: BackKeyBehavior,
    val volumeKeysBehavior: VolumeKeysBehavior,
    val marginHorizontal: Int,
    val marginVertical: Int,
    val toolbarHeightScaleFactor: Float,
    val extraKeysTextAllCaps: Boolean,
    val logLevel: Int,
    val terminalViewKeyLogging: Boolean,
    val pluginErrorNotifications: Boolean,
    val crashReportNotifications: Boolean,
    /**
     * The two soft-keyboard switches beyond plain "enabled", and the margin adjustment.
     *
     * These lived only in the deleted XML preference screens. The Termux page renders them, and without
     * a field here its switches had no state to read: the page wrote the preference and re-read it in
     * the same composition, so the row never moved and every control on that page looked broken.
     */
    val softKeyboardEnabledOnlyIfNoHardware: Boolean = false,
    val terminalMarginAdjustment: Boolean = false,
    val colorSchemeName: String,
    val fontName: String,
) {
    object Defaults {
        const val FONT_SIZE = 14
        const val SOFT_KEYBOARD_ENABLED = true
        const val KEEP_SCREEN_ON = false
        const val TOOLBAR_VISIBLE = true

        /**
         * Blinking is OFF by default, matching upstream's
         * `DEFAULT_IVALUE_TERMINAL_CURSOR_BLINK_RATE = 0`.
         *
         * The styling screen used to default this to true from its own store while the terminal read the
         * properties file, where the key is absent and therefore 0 — so the switch showed ON over a cursor
         * that was not blinking, and toggling it twice left the two agreeing only by accident.
         */
        const val CURSOR_BLINK = false
        const val BELL_ENABLED = true
        const val VIBRATE_ON_BELL = true
        /** Alias kept for callers that name the same value after the switch, not the property. */
        const val VIBRATION_ENABLED = VIBRATE_ON_BELL
        const val MARGIN = 0
        const val COLOR_SCHEME = "Default"

        /** 1: the level `TermuxAppSharedPreferences` defaults to when no level is stored. */
        const val LOG_LEVEL = 1

        /** The page height multiplier `termux.properties` defaults to. */
        const val TOOLBAR_HEIGHT_SCALE_FACTOR = 1f

        /** Extra-keys labels keep their authored case unless the user asks otherwise. */
        const val EXTRA_KEYS_TEXT_ALL_CAPS = false

        /** Notifications about a plugin misbehaving are on: silence is the thing that hides defects. */
        const val PLUGIN_ERROR_NOTIFICATIONS = true

        /** Crash-report notifications are on, for the same reason. */
        const val CRASH_REPORT_NOTIFICATIONS = true

        /**
         * The bundled font, which is what the terminal renders when `~/.termux/font.ttf` is absent.
         *
         * "default" is not one of the fonts on offer that has to be installed; it is the absence of an
         * installed font, which is why selecting it deletes the file rather than copying a new one over it.
         */
        const val FONT_NAME = "default"
    }
}

/** Cursor shapes the renderer understands. */
enum class CursorStyle(val value: String) {
    BLOCK("block"),
    UNDERLINE("underline"),
    BAR("bar"),
    ;

    companion object {
        fun fromString(value: String?): CursorStyle =
            entries.firstOrNull { it.value == value?.trim() } ?: BLOCK
    }
}

/** What the hardware back key sends. */
enum class BackKeyBehavior {
    /** Leave the app. */
    BACK,

    /** Send ESC to the terminal, which is what a shell's own back handling expects. */
    ESCAPE;

    companion object {
        fun fromString(value: String?): BackKeyBehavior =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: BACK
    }
}

/**
 * What the volume keys do.
 *
 * `VIRTUAL` sends escape sequences so a full-screen app or the shell sees them; `VOLUME` changes the
 * device's media volume. The names come from the settings screen; the properties file calls the first of
 * them `virtual` and the second `volume`.
 */
enum class VolumeKeysBehavior {
    VOLUME,
    FONT_SIZE;

    companion object {
        fun fromString(value: String?): VolumeKeysBehavior =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: VOLUME
    }
}

/**
 * A saved bundle of terminal settings.
 *
 * A profile is a named snapshot that can be applied as a unit. It carries only the fields the terminal
 * genuinely honours — applying one writes through the same store the individual switches use, so a profile
 * that claims a setting the terminal ignores can no longer exist.
 *
 * It used to carry a `themeName` as well, pointing into a second palette catalogue that never reached
 * `colors.properties`. A profile that stored a theme which applied nothing was worse than a profile that
 * stored no theme at all, so the field is gone; the palette now has exactly one catalogue and one way to
 * apply it, and a profile should carry it the same way once that is worth doing.
 */
data class Profile(
    val id: String,
    val name: String,
    val description: String? = null,
    val isDefault: Boolean = false,
    val fontName: String = TermuxSettings.Defaults.FONT_NAME,
    val fontSize: Int = TermuxSettings.Defaults.FONT_SIZE,
    val bellEnabled: Boolean = TermuxSettings.Defaults.BELL_ENABLED,
    val vibrationEnabled: Boolean = TermuxSettings.Defaults.VIBRATE_ON_BELL,
    val keepScreenOn: Boolean = TermuxSettings.Defaults.KEEP_SCREEN_ON,
    val softKeyboardEnabled: Boolean = TermuxSettings.Defaults.SOFT_KEYBOARD_ENABLED,
)
