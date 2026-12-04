package com.termux.app.ui.settings

import androidx.annotation.StringRes
import com.termux.R
import com.termux.app.styling.BuiltInColorSchemes

/**
 * Translated display names for the built-in colour schemes.
 *
 * [com.termux.app.styling.ColorScheme] is serialised: it is written into `colors.properties` and into the
 * user's own `~/.termux/colors` files. Translating the stored `name` would change the key the app looks
 * values up by, so the stored values stay English and only the text handed to the UI goes through here.
 *
 * Only resource ids are resolved here, never the strings themselves: this object has no
 * [android.content.Context], and returning ids keeps the lookup callable from any composable, which is
 * where `stringResource` can actually run. `null` means "no translation exists" — a user's own scheme — and
 * the caller must then show the stored name unchanged.
 *
 * The theme counterparts that used to live here are gone with the second palette catalogue they named.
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
}
