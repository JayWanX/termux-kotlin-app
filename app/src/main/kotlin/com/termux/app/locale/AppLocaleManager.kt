package com.termux.app.locale

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import java.util.Locale

/**
 * The app's own language choice, independent of the device language.
 *
 * Android's per-app language picker only exists on API 33+, and this app still supports API 24, so
 * relying on it alone would leave most devices with no way to override the UI language. The choice is
 * therefore stored here and applied by the app itself, which also means it works identically on every
 * supported version.
 *
 * The stored value is a BCP 47 language tag, or [TAG_SYSTEM] for "follow the device". It is read from
 * `SharedPreferences` rather than the settings `DataStore` on purpose: [wrap] runs inside
 * `attachBaseContext`, which is synchronous and cannot suspend to await a `Flow`, and a wrong or
 * blocked read there would silently change the language of the whole activity.
 */
object AppLocaleManager {

    /** Follow the device language. */
    const val TAG_SYSTEM = "system"

    /** English. */
    const val TAG_ENGLISH = "en"

    /** Simplified Chinese. */
    const val TAG_CHINESE_SIMPLIFIED = "zh-CN"

    /**
     * Every tag the setting offers, in the order the picker shows them.
     *
     * Kept in step with `arrays.xml` (`app_language_values`); changing one without the other makes the
     * dialog show a value that is then not recognised when chosen.
     */
    val SUPPORTED_TAGS = listOf(TAG_SYSTEM, TAG_ENGLISH, TAG_CHINESE_SIMPLIFIED)

    private const val PREFS_NAME = "termux_app_locale"
    private const val KEY_LANGUAGE = "app_language"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * The selected language tag, or [TAG_SYSTEM] when the user has never chosen one.
     *
     * A stored tag this build no longer ships (an app downgrade, or a hand-edited preferences file)
     * is treated as "follow the system" rather than being passed through: an unsupported tag would
     * otherwise leave the UI in whatever locale the framework manages to parse.
     */
    fun getSelectedTag(context: Context): String {
        val stored = prefs(context).getString(KEY_LANGUAGE, TAG_SYSTEM) ?: TAG_SYSTEM
        return if (stored in SUPPORTED_TAGS) stored else TAG_SYSTEM
    }

    /** Stores [tag]; an unsupported value is ignored so the setting cannot be corrupted from the UI. */
    fun setSelectedTag(context: Context, tag: String) {
        if (tag !in SUPPORTED_TAGS) return
        prefs(context).edit().putString(KEY_LANGUAGE, tag).apply()
    }

    /**
     * Returns [base] with the chosen locale applied, for use from `attachBaseContext`.
     *
     * When the user follows the system the context is returned untouched, and the process default is
     * reset to the device locale so a previously chosen language does not keep formatting numbers and
     * dates after the user switches back.
     */
    fun wrap(base: Context): Context {
        val tag = getSelectedTag(base)

        if (tag == TAG_SYSTEM) {
            val deviceLocale = base.resources.configuration.locales.takeIf { it.size() > 0 }?.get(0)
            if (deviceLocale != null) Locale.setDefault(deviceLocale)
            return base
        }

        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)

        // setLocales, not setLocale: on API 24+ the LocaleList is what Resources reads when resolving
        // a string, and setting only the single locale leaves the list pointing at the old language.
        val configuration = Configuration(base.resources.configuration)
        configuration.setLocales(LocaleList(locale))
        return base.createConfigurationContext(configuration)
    }
}
