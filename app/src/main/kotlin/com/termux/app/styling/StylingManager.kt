package com.termux.app.styling

import android.graphics.Typeface
import com.termux.shared.logger.Logger
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads the palette catalogue and the font catalogue. Writes nothing.
 *
 * It used to write too — a `termux_styling` DataStore, `colors.properties` and `termux.properties` — and
 * that was the defect: a second writer that no screen read back, sitting beside the one the terminal
 * actually reads. `StylingManager.initialize()` was supposed to load the saved values into memory on
 * startup and had no callers anywhere in the project, so the screen always opened showing "Default" no
 * matter what the user had chosen.
 *
 * Applying a setting now belongs to [com.termux.app.ui.settings.data.TerminalSettingsStore], which is the
 * one writer that both screens use and that puts values where the terminal looks. This object is what is
 * left of the manager once every write moved there: the catalogues themselves.
 */
@Singleton
class StylingManager @Inject constructor(
    private val fonts: TerminalFonts,
) {
    companion object {
        private const val LOG_TAG = "StylingManager"

        /** Where a user's own palette JSON files live, as upstream's styling add-on defines it. */
        private val CUSTOM_SCHEMES_DIR: File
            get() = File(com.termux.shared.termux.TermuxConstants.TERMUX_DATA_HOME_DIR_PATH, "colors")
    }

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    /**
     * Every palette on offer: the built-in ones, then any JSON scheme in `~/.termux/colors`.
     *
     * Sorted so a built-in is never duplicated by a user file of the same name, and so the list is stable
     * between openings; the screen keys its rows on [ColorScheme.name], which needs that stability.
     */
    fun getAvailableSchemes(): List<ColorScheme> {
        val builtIn = BuiltInColorSchemes.getAll()
        val names = builtIn.map { it.name }.toMutableSet()

        val custom = loadCustomSchemes().filter { names.add(it.name) }
        return builtIn + custom
    }

    /** One palette by name: built-in first, then the user's own files. */
    fun getColorScheme(name: String): ColorScheme? =
        BuiltInColorSchemes.getByName(name)
            ?: loadCustomSchemes().firstOrNull { it.name.equals(name, ignoreCase = true) }

    private fun loadCustomSchemes(): List<ColorScheme> {
        val dir = CUSTOM_SCHEMES_DIR
        if (!dir.isDirectory) return emptyList()

        return dir.listFiles()
            ?.filter { it.isFile && it.extension.equals("json", ignoreCase = true) }
            ?.sortedBy { it.name.lowercase() }
            ?.mapNotNull { file ->
                runCatching { json.decodeFromString<ColorScheme>(file.readText()) }
                    .onFailure { Logger.logWarn(LOG_TAG, "could not read ${file.name}: ${it.message}") }
                    .getOrNull()
            }
            ?: emptyList()
    }

    /** The fonts that can actually be rendered. See [TerminalFonts.available]. */
    fun getAvailableFonts(): List<TerminalFonts.Entry> = fonts.available()

    /** The typeface [name] would render with, for a preview. */
    fun typefaceOf(name: String): Typeface = fonts.typefaceOf(name)

    /** Saves a palette as a JSON file under `~/.termux/colors`. */
    fun saveCustomScheme(scheme: ColorScheme): Boolean = runCatching {
        val dir = CUSTOM_SCHEMES_DIR
        dir.mkdirs()
        File(dir, "${scheme.name.lowercase().replace(' ', '_')}.json").writeText(json.encodeToString(scheme))
        true
    }.onFailure {
        Logger.logError(LOG_TAG, "could not save ${scheme.name}: ${it.message}")
    }.getOrDefault(false)
    /** Deletes a saved palette file. */
    fun deleteCustomScheme(name: String): Boolean {
        val file = File(CUSTOM_SCHEMES_DIR, "${name.lowercase().replace(' ', '_')}.json")
        return file.isFile && file.delete()
    }
}
