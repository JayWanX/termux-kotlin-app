package com.termux.app.ui.settings

import android.content.Context
import androidx.compose.runtime.Composable

/**
 * A settings category that is only present when its feature is present.
 *
 * **Why this indirection exists.** `scripts/check-layering.sh` enforces one rule above all others: delete
 * `com.termux.app.ai` and the app must still compile and run, with the assistant simply gone. The
 * assistant's configuration belongs on the settings screen — it is nine settings of a whole feature, and
 * it used to be three taps down — but writing those rows into the settings screen would make neutral code
 * import the assistant, and the deletion invariant would be false. The first version of this round did
 * exactly that, and CI caught it before a single test ran.
 *
 * So the rows stay inside the `ai` package and this side knows only a class name. Nothing neutral imports
 * the assistant; when the package is deleted the lookup fails and the category is not built, which is the
 * behaviour the rule asks for. This mirrors what the project already does in `root_preferences.xml`, which
 * names `com.termux.app.ai.AssistantPreferencesFragment` as a string and has never counted as a leak.
 *
 * Resolution happens once per settings screen, not per recomposition — see [rememberOptionalSettingsSection].
 */
interface OptionalSettingsSection {
    /** Draws the rows of this section. */
    @Composable
    fun Content(searchQuery: String)
}

/**
 * Builds [OptionalSettingsSection]s by class name.
 *
 * Any failure — class absent, class present but broken, constructor throwing — yields null rather than an
 * exception. A settings screen that will not open because an optional feature failed to load would be a
 * worse outcome than one that quietly lacks that category, and the whole point is that the app stays usable
 * without the feature.
 */
object OptionalSettingsSections {

    /** The assistant's configuration section. Absent when the assistant package is deleted. */
    const val ASSISTANT = "com.termux.app.ai.AssistantSettingsSection"

    fun load(className: String, context: Context): OptionalSettingsSection? = runCatching {
        val cls = Class.forName(className, false, context.classLoader)
        val instance = cls.getDeclaredConstructor().newInstance()
        instance as? OptionalSettingsSection
    }.onFailure {
        // Debug-level: "the optional section is not installed" is the expected state in a build without
        // the assistant, not a fault worth surfacing.
        com.termux.shared.logger.Logger.logDebug(
            "OptionalSettingsSections",
            "optional settings section $className unavailable: ${it.javaClass.simpleName}",
        )
    }.getOrNull()
}
