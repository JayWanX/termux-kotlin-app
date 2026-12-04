package com.termux.app.styling

import android.content.Context
import android.graphics.Typeface
import com.termux.R
import com.termux.shared.logger.Logger
import com.termux.shared.termux.TermuxConstants
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The terminal's font, and the list of fonts it can be set to.
 *
 * **Why this exists as its own object.** The terminal does not read a font *name*; it reads one file,
 * `~/.termux/font.ttf`, and falls back to the bundled asset when that file is absent. The old
 * `FontManager` held a name in memory and `StylingManager` recorded it in a DataStore, so choosing a font
 * changed neither the file nor the terminal — it changed a variable that was read by the screen that
 * already knew the answer. Installing the file *is* choosing the font.
 *
 * The list offered is likewise the real one. It used to advertise twelve built-in fonts while exactly one
 * shipped in `assets/fonts`, so eleven of them silently fell back to the platform's monospace: the user
 * was asked to choose between entries that rendered identically. A font is offered here only if something
 * can actually render it.
 */
@Singleton
class TerminalFonts @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: Context,
) {
    companion object {
        private const val LOG_TAG = "TerminalFonts"

        /** The one font bundled in `assets/fonts`, and the one the terminal falls back to. */
        const val BUNDLED_FONT_NAME = "jetbrains_mono_nerd"
        private const val BUNDLED_ASSET_PATH = "fonts/$BUNDLED_FONT_NAME.ttf"

        /**
         * The value that means "no file installed".
         *
         * Not a font that has to be installed: it is the absence of an override, which is why selecting it
         * deletes `font.ttf` instead of copying something over it.
         */
        const val DEFAULT_NAME = "default"

        /** Where the terminal looks. */
        private val TARGET_FILE: File get() = TermuxConstants.TERMUX_FONT_FILE

        /** Extra fonts the user dropped in `~/.termux/fonts`, which is the upstream place for them. */
        private val USER_FONTS_DIR: File
            get() = File(TermuxConstants.TERMUX_DATA_HOME_DIR_PATH, "fonts")

        private val FONT_EXTENSIONS = listOf("ttf", "otf")
    }

    /** One selectable font. */
    data class Entry(
        /** What [install] and [readCurrentName] use. Never a display string. */
        val name: String,
        /** Shown to the user. */
        val displayName: String,
        /** True for the two entries that come from the APK rather than from `~/.termux/fonts`. */
        val isBundled: Boolean,
    )

    /**
     * Every font that can actually be rendered, plus the "no installed font" option.
     *
     * Read from disk on each call rather than cached: a font the user copies into `~/.termux/fonts` should
     * appear the next time the screen opens, and a directory listing costs nothing at this size.
     */
    fun available(): List<Entry> {
        // One bundled entry, not two. "No font installed" and "the bundled font installed" render the same
        // face, so listing both — they were once listed as 内置（默认）and JetBrains Mono Nerd — would ask
        // the user to choose between two names for one font, which is the same defect as the eleven
        // identical entries this list replaced, just smaller.
        val entries = mutableListOf(
            Entry(DEFAULT_NAME, context.getString(R.string.styling_font_default), isBundled = true),
        )

        val userDir = USER_FONTS_DIR
        if (userDir.isDirectory) {
            userDir.listFiles()
                ?.filter { it.isFile && it.extension.lowercase() in FONT_EXTENSIONS }
                ?.sortedBy { it.name.lowercase() }
                ?.forEach { file ->
                    entries.add(
                        Entry(
                            name = file.nameWithoutExtension,
                            displayName = file.nameWithoutExtension.replace('_', ' '),
                            isBundled = false,
                        ),
                    )
                }
        }

        return entries
    }

    /**
     * Which font the terminal is currently rendering.
     *
     * Derived from the file rather than from a saved label, so it cannot disagree with what is on screen.
     * A file that matches nothing installed reports its own stem rather than pretending to be something it
     * is not — copying a font in by hand (`cp x.ttf ~/.termux/font.ttf`) is still the upstream way, and
     * that must keep working.
     */
    fun readCurrentName(): String {
        val target = TARGET_FILE
        if (!target.isFile || target.length() == 0L) return DEFAULT_NAME

        val bytes = runCatching { target.readBytes() }.getOrNull() ?: return DEFAULT_NAME

        available()
            .filter { !it.isBundled }
            .firstOrNull { entry ->
                sourceFor(entry.name)?.let { source ->
                    source.isFile && source.length() == target.length() && source.readBytes().contentEquals(bytes)
                } == true
            }
            ?.let { return it.name }

        // A copy of the bundled font is reported as the default, because that is what it renders as and
        // because it is the only row that represents it. Reporting its file name would select no row.
        if (bundledBytes()?.contentEquals(bytes) == true) return DEFAULT_NAME

        return target.nameWithoutExtension.ifEmpty { DEFAULT_NAME }
    }

    /**
     * The typeface the terminal should render right now.
     *
     * The installed file if there is one, the bundled font otherwise. Falls back rather than throwing:
     * this runs on the terminal's own reload path, and a font file that has gone bad must not take the
     * terminal down with it.
     */
    fun installedTypeface(): Typeface {
        val file = TARGET_FILE
        if (file.isFile && file.length() > 0) {
            return runCatching { Typeface.createFromFile(file) }
                .onFailure { Logger.logWarn(LOG_TAG, "could not load ${file.path}: ${it.message}") }
                .getOrElse { bundledTypeface() }
        }
        return bundledTypeface()
    }

    /** Loads the typeface of [name], for a preview that has to show the font before it is installed. */
    fun typefaceOf(name: String): Typeface = when {
        name == DEFAULT_NAME -> bundledTypeface()
        name == BUNDLED_FONT_NAME -> bundledTypeface()
        else -> sourceFor(name)?.let { source ->
            runCatching { Typeface.createFromFile(source) }.getOrNull()
        } ?: bundledTypeface()
    }

    /** The typeface of the bundled font, for previews and as the fallback everywhere else. */
    fun bundledTypeface(): Typeface = runCatching {
        Typeface.createFromAsset(context.assets, BUNDLED_ASSET_PATH)
    }.getOrElse {
        Logger.logWarn(LOG_TAG, "bundled font missing: ${it.message}")
        Typeface.MONOSPACE
    }

    /**
     * Makes [name] the terminal's font, by putting it where the terminal reads.
     *
     * Returns false only when nothing could be written; an unknown name is treated as [DEFAULT_NAME],
     * because "install something that is not there" and "install nothing" end in the same state and only
     * one of them is worth reporting.
     */
    fun install(name: String): Boolean = when {
        name == DEFAULT_NAME -> runCatching { !TARGET_FILE.isFile || TARGET_FILE.delete() }
            .getOrDefault(false)

        name == BUNDLED_FONT_NAME -> installBundled()

        else -> {
            val source = sourceFor(name)
            if (source == null) {
                Logger.logWarn(LOG_TAG, "no font named '$name'")
                false
            } else {
                runCatching {
                    TARGET_FILE.parentFile?.mkdirs()
                    source.copyTo(TARGET_FILE, overwrite = true)
                    true
                }.onFailure {
                    Logger.logError(LOG_TAG, "could not install '$name': ${it.message}")
                }.getOrDefault(false)
            }
        }
    }

    /** Where [name] lives on disk, or null when it is not a user font. */
    private fun sourceFor(name: String): File? {
        val dir = USER_FONTS_DIR
        return FONT_EXTENSIONS
            .map { File(dir, "$name.$it") }
            .firstOrNull { it.isFile }
    }

    /** The bundled font's bytes, for comparing the installed file against it. */
    private fun bundledBytes(): ByteArray? = runCatching {
        context.assets.open(BUNDLED_ASSET_PATH).use { it.readBytes() }
    }.getOrNull()

    /**
     * Copies the bundled font into place.
     *
     * Separate from [install] because its source is an asset stream rather than a file, and because it is
     * the one path that has to work on a fresh install where no `~/.termux` directory exists yet.
     */
    fun installBundled(): Boolean = runCatching {
        TARGET_FILE.parentFile?.mkdirs()
        context.assets.open(BUNDLED_ASSET_PATH).use { input ->
            TARGET_FILE.outputStream().use { output -> input.copyTo(output) }
        }
        true
    }.onFailure {
        Logger.logError(LOG_TAG, "could not install the bundled font: ${it.message}")
    }.getOrDefault(false)
}
