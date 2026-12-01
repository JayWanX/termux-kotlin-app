package com.termux.app.ui.settings

import androidx.annotation.StringRes
import com.termux.R
import com.termux.app.styling.BuiltInColorSchemes
import com.termux.app.ui.settings.data.Theme

/**
 * Translated display names for the built-in colour schemes and themes.
 *
 * Both models are serialised: [com.termux.app.styling.ColorScheme] is written to the styling
 * DataStore and to the custom schemes directory under `~/.termux/colors`, and [Theme] carries a
 * stable [Theme.id] that the settings store persists. Translating the stored field would change the
 * key the app looks values up by, so the stored values stay English and only the text handed to the
 * UI goes through here.
 *
 * Only resource ids are resolved here, never the strings themselves: this object has no
 * [android.content.Context], and returning ids keeps the lookup callable from any composable, which
 * is where `stringResource` can actually run. `null` means "no translation exists" — a user's own
 * scheme or a plugin-provided theme — and the caller must then show the stored name unchanged.
 */
object LocalizedNames {

    /** Display-name resource for a built-in colour scheme, matched on its stored English name. */
    @StringRes
    fun colorSchemeNameRes(storedName: String): Int? = when (storedName) {
        BuiltInColorSchemes.Default.name -> R.string.color_scheme_default
        BuiltInColorSchemes.Dracula.name -> R.string.color_scheme_dracula
        BuiltInColorSchemes.Monokai.name -> R.string.color_scheme_monokai
        BuiltInColorSchemes.SolarizedDark.name -> R.string.color_scheme_solarized_dark
        BuiltInColorSchemes.SolarizedLight.name -> R.string.color_scheme_solarized_light
        BuiltInColorSchemes.Nord.name -> R.string.color_scheme_nord
        BuiltInColorSchemes.OneDark.name -> R.string.color_scheme_one_dark
        BuiltInColorSchemes.GruvboxDark.name -> R.string.color_scheme_gruvbox_dark
        BuiltInColorSchemes.TokyoNight.name -> R.string.color_scheme_tokyo_night
        BuiltInColorSchemes.Catppuccin.name -> R.string.color_scheme_catppuccin_mocha
        BuiltInColorSchemes.Matrix.name -> R.string.color_scheme_matrix
        else -> null
    }

    /** Description resource for a built-in colour scheme, matched on its stored description. */
    @StringRes
    fun colorSchemeDescriptionRes(storedDescription: String): Int? = when (storedDescription) {
        BuiltInColorSchemes.Default.description -> R.string.color_scheme_default_description
        BuiltInColorSchemes.Dracula.description -> R.string.color_scheme_dracula_description
        BuiltInColorSchemes.Monokai.description -> R.string.color_scheme_monokai_description
        BuiltInColorSchemes.SolarizedDark.description -> R.string.color_scheme_solarized_dark_description
        BuiltInColorSchemes.SolarizedLight.description -> R.string.color_scheme_solarized_light_description
        BuiltInColorSchemes.Nord.description -> R.string.color_scheme_nord_description
        BuiltInColorSchemes.OneDark.description -> R.string.color_scheme_one_dark_description
        BuiltInColorSchemes.GruvboxDark.description -> R.string.color_scheme_gruvbox_dark_description
        BuiltInColorSchemes.TokyoNight.description -> R.string.color_scheme_tokyo_night_description
        BuiltInColorSchemes.Catppuccin.description -> R.string.color_scheme_catppuccin_mocha_description
        BuiltInColorSchemes.Matrix.description -> R.string.color_scheme_matrix_description
        else -> null
    }

    /** Display-name resource for a built-in theme, matched on its stable [Theme.id]. */
    @StringRes
    fun themeNameRes(themeId: String?): Int? = when (themeId) {
        Theme.DARK_STEEL.id -> R.string.theme_dark_steel
        Theme.MOLTEN_BLUE.id -> R.string.theme_molten_blue
        Theme.OBSIDIAN.id -> R.string.theme_obsidian
        Theme.SOLARIZED_DARK.id -> R.string.theme_solarized_dark
        Theme.SOLARIZED_LIGHT.id -> R.string.theme_solarized_light
        Theme.GRUVBOX_DARK.id -> R.string.theme_gruvbox_dark
        Theme.GRUVBOX_LIGHT.id -> R.string.theme_gruvbox_light
        Theme.DRACULA.id -> R.string.theme_dracula
        Theme.NORD.id -> R.string.theme_nord
        Theme.HIGH_CONTRAST.id -> R.string.theme_high_contrast
        else -> null
    }
}
