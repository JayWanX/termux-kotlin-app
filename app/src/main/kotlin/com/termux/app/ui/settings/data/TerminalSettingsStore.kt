package com.termux.app.ui.settings.data

import android.content.Context
import android.content.Intent
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.termux.shared.logger.Logger
import com.termux.shared.termux.TermuxConstants
import com.termux.app.styling.TerminalFonts
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences
import com.termux.shared.termux.settings.properties.TermuxPropertyConstants as PropertyConstants
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** The app's own DataStore, holding only values that have nowhere else to live. */
private val Context.uiStateStore: DataStore<Preferences> by preferencesDataStore(name = "termux_ui_state")

/**
 * The app's terminal settings, held in exactly one place.
 *
 * **Why this is a rewrite.** Settings used to live in three stores at once: a DataStore
 * (`SettingsDataStore`), a second DataStore with its own key namespace (`TerminalSettingsRepository`), and
 * the upstream `TermuxAppSharedPreferences` / `termux.properties` pair that the terminal actually reads.
 * Nothing bridged them. The visible result was that most switches on the settings screen saved a value the
 * terminal never looked at — font size, soft keyboard, keep-screen-on, bell, vibration, toolbar visibility,
 * margins, back key, volume keys — while a few appeared to work only because a second writer happened to
 * touch the file the terminal reads.
 *
 * There is now one writer, and it writes where the terminal reads:
 *
 * - **`TermuxAppSharedPreferences`** for values the app reads on its own behalf.
 * - **`termux.properties`** for values the terminal reads from its properties file.
 * - **`colors.properties`** for the palette, which is a file rather than a preference.
 *
 * Settings that had no consumer anywhere — line spacing, ligatures, dynamic colour — were removed rather
 * than wired to nothing, on the same reasoning that removed the bold-text switch.
 */
@Singleton
class TerminalSettingsStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val fonts: TerminalFonts,
) {
    companion object {
        private const val LOG_TAG = "TerminalSettingsStore"

        /**
         * Blink period written when blinking is on.
         *
         * Must stay inside the renderer's accepted range (100..2000); outside it the renderer silently
         * disables blinking, which would look exactly like the bug this setting used to have.
         */
        const val CURSOR_BLINK_RATE_MS = 500
    }

    /**
     * A change counter, bumped on every write.
     *
     * The upstream `TermuxAppSharedPreferences` has no observability, and adding one would mean patching a
     * file deliberately kept close to upstream. A counter is enough: readers combine it with a fresh
     * [read], so any write is visible immediately.
     */
    private val revision = MutableStateFlow(0)

    private val prefs: TermuxAppSharedPreferences?
        get() = TermuxAppSharedPreferences.build(context, false)

    /** The selected palette's name. Stored here because `colors.properties` holds colours, not names. */
    private val schemeNameKey = stringPreferencesKey("selected_color_scheme")

    // ---------------------------------------------------------------- reading

    /**
     * The current settings, re-emitted whenever anything is written.
     *
     * Re-read rather than cached: SharedPreferences is an in-memory map after the first load and the
     * properties file is small, so a read is cheap — and a cache would have to be invalidated by every
     * writer, which is exactly the coupling this consolidation removes.
     *
     * The scheme name is primed inside the flow rather than left to the caller. It lives in a DataStore and
     * [read] is synchronous, so without this the first emission always reported the default palette no
     * matter what was applied — which is exactly how the styling screen came up with "Default" selected
     * every time. Putting the priming here means no caller can forget it.
     */
    val settingsFlow: Flow<TermuxSettings> = revision
        .onStart { loadSchemeName() }
        .map { read() }

    /** Reads the current settings once. */
    fun read(): TermuxSettings {
        val properties = readProperties()
        val app = prefs
        return TermuxSettings(
            fontSize = app?.getFontSize() ?: TermuxSettings.Defaults.FONT_SIZE,
            softKeyboardEnabled = app?.isSoftKeyboardEnabled()
                ?: TermuxSettings.Defaults.SOFT_KEYBOARD_ENABLED,
            keepScreenOn = app?.shouldKeepScreenOn() ?: TermuxSettings.Defaults.KEEP_SCREEN_ON,
            toolbarVisible = app?.shouldShowTerminalToolbar()
                ?: TermuxSettings.Defaults.TOOLBAR_VISIBLE,
            cursorBlink = (properties.int(PropertyConstants.KEY_TERMINAL_CURSOR_BLINK_RATE)) > 0,
            cursorStyle = CursorStyle.fromString(
                properties[PropertyConstants.KEY_TERMINAL_CURSOR_STYLE],
            ),
            bellEnabled = properties[PropertyConstants.KEY_BELL_BEHAVIOUR]
                ?.let { it != PropertyConstants.VALUE_BELL_BEHAVIOUR_IGNORE } ?: true,
            vibrateOnBell = properties[PropertyConstants.KEY_BELL_BEHAVIOUR]
                ?.let { it == PropertyConstants.VALUE_BELL_BEHAVIOUR_VIBRATE } ?: true,
            backKeyBehavior = if (
                properties[PropertyConstants.KEY_BACK_KEY_BEHAVIOUR] ==
                PropertyConstants.IVALUE_BACK_KEY_BEHAVIOUR_ESCAPE
            ) {
                BackKeyBehavior.ESCAPE
            } else {
                BackKeyBehavior.BACK
            },
            volumeKeysBehavior = if (
                properties[PropertyConstants.KEY_VOLUME_KEYS_BEHAVIOUR] ==
                PropertyConstants.IVALUE_VOLUME_KEY_BEHAVIOUR_VIRTUAL
            ) {
                VolumeKeysBehavior.FONT_SIZE
            } else {
                VolumeKeysBehavior.VOLUME
            },
            marginHorizontal = properties
                .int(PropertyConstants.KEY_TERMINAL_MARGIN_HORIZONTAL)
                .coerceIn(
                    PropertyConstants.IVALUE_TERMINAL_MARGIN_HORIZONTAL_MIN,
                    PropertyConstants.IVALUE_TERMINAL_MARGIN_HORIZONTAL_MAX,
                ),
            marginVertical = properties
                .int(PropertyConstants.KEY_TERMINAL_MARGIN_VERTICAL)
                .coerceIn(
                    PropertyConstants.IVALUE_TERMINAL_MARGIN_VERTICAL_MIN,
                    PropertyConstants.IVALUE_TERMINAL_MARGIN_VERTICAL_MAX,
                ),
            toolbarHeightScaleFactor = runCatching {
                properties[PropertyConstants.KEY_TERMINAL_TOOLBAR_HEIGHT_SCALE_FACTOR]
                    ?.toFloatOrNull()
            }.getOrNull() ?: TermuxSettings.Defaults.TOOLBAR_HEIGHT_SCALE_FACTOR,
            extraKeysTextAllCaps = runCatching {
                properties[PropertyConstants.KEY_EXTRA_KEYS_TEXT_ALL_CAPS]
                    ?.toBooleanStrictOrNull()
            }.getOrNull() ?: TermuxSettings.Defaults.EXTRA_KEYS_TEXT_ALL_CAPS,
            logLevel = runCatching { app?.getLogLevel() }.getOrNull()
                ?: TermuxSettings.Defaults.LOG_LEVEL,
            terminalViewKeyLogging = runCatching { app?.isTerminalViewKeyLoggingEnabled() }
                .getOrNull() ?: false,
            pluginErrorNotifications = runCatching {
                app?.arePluginErrorNotificationsEnabled(true)
            }.getOrNull() ?: TermuxSettings.Defaults.PLUGIN_ERROR_NOTIFICATIONS,
            crashReportNotifications = runCatching {
                app?.areCrashReportNotificationsEnabled(true)
            }.getOrNull() ?: TermuxSettings.Defaults.CRASH_REPORT_NOTIFICATIONS,
            softKeyboardEnabledOnlyIfNoHardware = runCatching {
                app?.isSoftKeyboardEnabledOnlyIfNoHardware()
            }.getOrNull() ?: false,
            terminalMarginAdjustment = runCatching {
                app?.isTerminalMarginAdjustmentEnabled()
            }.getOrNull() ?: false,
            colorSchemeName = lastSchemeName ?: TermuxSettings.Defaults.COLOR_SCHEME,
            fontName = fonts.readCurrentName(),
        )
    }

    // ---------------------------------------------------------------- writing

    suspend fun setFontSize(size: Int) = write { prefs?.setFontSize(size.coerceIn(8, 256)) }

    suspend fun setSoftKeyboardEnabled(enabled: Boolean) = write {
        prefs?.setSoftKeyboardEnabled(enabled)
    }

    suspend fun setKeepScreenOn(enabled: Boolean) = write { prefs?.setKeepScreenOn(enabled) }

    suspend fun setToolbarVisible(visible: Boolean) = write {
        prefs?.setShowTerminalToolbar(visible)
    }

    suspend fun setCursorBlink(enabled: Boolean) = write {
        writeProperty(
            PropertyConstants.KEY_TERMINAL_CURSOR_BLINK_RATE,
            if (enabled) CURSOR_BLINK_RATE_MS.toString() else "0",
        )
    }

    suspend fun setCursorStyle(style: CursorStyle) = write {
        writeProperty(PropertyConstants.KEY_TERMINAL_CURSOR_STYLE, style.value)
    }

    /**
     * Bell behaviour, mapped from the two switches the screen shows onto the one property that exists.
     *
     * `bell-character` accepts `beep`, `vibrate` or `ignore`; there is no way to express "bell and
     * vibration" as independent booleans. Vibration wins when both are on, because it is the silent
     * option and was historically the Termux default.
     */
    suspend fun setBell(enabled: Boolean, vibrate: Boolean) = write {
        writeProperty(
            PropertyConstants.KEY_BELL_BEHAVIOUR,
            when {
                !enabled -> PropertyConstants.VALUE_BELL_BEHAVIOUR_IGNORE
                vibrate -> PropertyConstants.VALUE_BELL_BEHAVIOUR_VIBRATE
                else -> PropertyConstants.VALUE_BELL_BEHAVIOUR_BEEP
            },
        )
    }

    // ------------------------------------------------------------ debugging

    /**
     * The debugging switches.
     *
     * They live in `TermuxAppSharedPreferences` alongside the terminal settings, so they are read and
     * written here for the same reason the others are: one place to read, one place to write, and the
     * screen never touches storage directly. None of them affects the terminal, so they do not drive the
     * reload the others do — the broadcast is still sent because the cost is one and a stale log-level
     * switch is worse than a redundant notification.
     */
    fun logLevel(): Int = runCatching { prefs?.getLogLevel() ?: 1 }.getOrDefault(1)

    suspend fun setLogLevel(level: Int) = write { prefs?.setLogLevel(context, level) }

    fun terminalViewKeyLogging(): Boolean =
        runCatching { prefs?.isTerminalViewKeyLoggingEnabled() ?: false }.getOrDefault(false)

    suspend fun setTerminalViewKeyLogging(enabled: Boolean) =
        write { prefs?.setTerminalViewKeyLoggingEnabled(enabled) }

    fun pluginErrorNotifications(): Boolean =
        runCatching { prefs?.arePluginErrorNotificationsEnabled(true) ?: true }.getOrDefault(true)

    suspend fun setPluginErrorNotifications(enabled: Boolean) =
        write { prefs?.setPluginErrorNotificationsEnabled(enabled) }

    fun crashReportNotifications(): Boolean =
        runCatching { prefs?.areCrashReportNotificationsEnabled(true) ?: true }.getOrDefault(true)

    suspend fun setCrashReportNotifications(enabled: Boolean) =
        write { prefs?.setCrashReportNotificationsEnabled(enabled) }

    // ---------------------------------------------- keyboard and margin adjustment

    /**
     * The two switches the deleted Terminal I/O and Terminal View screens owned.
     *
     * They are on [TermuxSettings]'s flow so the Termux page's rows follow their own writes. Reading the
     * prefs object directly from the composable, which is what the page used to do, gives a value that is
     * only ever sampled once: the toggle writes, the file changes, and nothing re-reads it.
     */
    suspend fun setSoftKeyboardEnabledOnlyIfNoHardware(enabled: Boolean) = write {
        prefs?.setSoftKeyboardEnabledOnlyIfNoHardware(enabled)
    }

    suspend fun setTerminalMarginAdjustment(enabled: Boolean) = write {
        prefs?.setTerminalMarginAdjustment(enabled)
    }

    // ------------------------------------------------- layout: margins, height, caps

    /**
     * The layout properties the terminal reads from `termux.properties`.
     *
     * These were reachable only from the inherited XML preference screen, which is being deleted, so
     * they are exposed here for the same reason as the rest: one place to read, one place to write.
     */
    fun terminalMarginHorizontal(): Int =
        readProperties().int(PropertyConstants.KEY_TERMINAL_MARGIN_HORIZONTAL)

    fun terminalMarginVertical(): Int =
        readProperties().int(PropertyConstants.KEY_TERMINAL_MARGIN_VERTICAL)

    fun toolbarHeightScaleFactor(): Float =
        readProperties()[PropertyConstants.KEY_TERMINAL_TOOLBAR_HEIGHT_SCALE_FACTOR]
            ?.toFloatOrNull() ?: 1f

    suspend fun setToolbarHeightScaleFactor(factor: Float) = write {
        writeProperty(
            PropertyConstants.KEY_TERMINAL_TOOLBAR_HEIGHT_SCALE_FACTOR,
            factor.coerceIn(0.5f, 3f).toString(),
        )
    }

    fun extraKeysTextAllCaps(): Boolean =
        readProperties()[PropertyConstants.KEY_EXTRA_KEYS_TEXT_ALL_CAPS]
            ?.toBooleanStrictOrNull() ?: false

    suspend fun setExtraKeysTextAllCaps(enabled: Boolean) = write {
        writeProperty(
            PropertyConstants.KEY_EXTRA_KEYS_TEXT_ALL_CAPS,
            enabled.toString(),
        )
    }

    suspend fun setBackKeyBehavior(behaviour: BackKeyBehavior) = write {
        writeProperty(
            PropertyConstants.KEY_BACK_KEY_BEHAVIOUR,
            if (behaviour == BackKeyBehavior.ESCAPE) {
                PropertyConstants.IVALUE_BACK_KEY_BEHAVIOUR_ESCAPE
            } else {
                PropertyConstants.IVALUE_BACK_KEY_BEHAVIOUR_BACK
            },
        )
    }

    suspend fun setVolumeKeysBehavior(behaviour: VolumeKeysBehavior) = write {
        // "virtual" is upstream's name for "the volume keys send escape sequences", which is what this app
        // calls "adjust font size".
        writeProperty(
            PropertyConstants.KEY_VOLUME_KEYS_BEHAVIOUR,
            if (behaviour == VolumeKeysBehavior.FONT_SIZE) {
                PropertyConstants.IVALUE_VOLUME_KEY_BEHAVIOUR_VIRTUAL
            } else {
                PropertyConstants.IVALUE_VOLUME_KEY_BEHAVIOUR_VOLUME
            },
        )
    }

    suspend fun setMargins(horizontal: Int, vertical: Int) = write {
        writeProperty(
            PropertyConstants.KEY_TERMINAL_MARGIN_HORIZONTAL,
            horizontal.coerceIn(
                PropertyConstants.IVALUE_TERMINAL_MARGIN_HORIZONTAL_MIN,
                PropertyConstants.IVALUE_TERMINAL_MARGIN_HORIZONTAL_MAX,
            ).toString(),
        )
        writeProperty(
            PropertyConstants.KEY_TERMINAL_MARGIN_VERTICAL,
            vertical.coerceIn(
                PropertyConstants.IVALUE_TERMINAL_MARGIN_VERTICAL_MIN,
                PropertyConstants.IVALUE_TERMINAL_MARGIN_VERTICAL_MAX,
            ).toString(),
        )
    }

    /**
     * Applies a palette and remembers its name.
     *
     * @param name the scheme's identifier, shown as selected in the picker.
     * @param colors the `colors.properties` entries, already formatted as `key=#RRGGBB`.
     */
    suspend fun setColorScheme(name: String, colors: Map<String, String>) {
        // The name is remembered first because it is a different store, and the write below is the one that
        // announces the change. Doing it the other way round would broadcast a reload for a palette the UI
        // has not recorded yet.
        rememberSchemeName(name)
        write { writeColorsProperties(name, colors) }
    }

    /**
     * Installs a font and makes the terminal reload.
     *
     * The write is the file itself; there is no name to record, because [read] derives the current font
     * from that file. Recording a name as well would be a second truth that a manual `cp` into
     * `~/.termux/font.ttf` would leave stale.
     */
    suspend fun setFont(name: String) = write { fonts.install(name) }

    /**
     * Runs [block], announces the change, and asks the terminal to reload.
     *
     * Every write goes through here, which makes "the setting applied" a property of the store rather than
     * something each setter has to remember. Forgetting the broadcast is precisely how colour and font
     * changes used to require an app restart.
     */
    private suspend fun write(block: () -> Unit) {
        withContext(Dispatchers.IO) {
            runCatching(block).onFailure {
                Logger.logError(LOG_TAG, "could not write a setting: ${it.message}")
            }
            // A change can alter the toolbar height, the bell, key handling or the palette, so the activity
            // reloads its properties rather than the store trying to know which applies.
            runCatching {
                context.sendBroadcast(
                    Intent(TermuxConstants.TERMUX_APP.TERMUX_ACTIVITY.ACTION_RELOAD_STYLE).putExtra(
                        TermuxConstants.TERMUX_APP.TERMUX_ACTIVITY.EXTRA_RECREATE_ACTIVITY,
                        false,
                    ),
                )
            }
            revision.value += 1
        }
    }

    // ------------------------------------------------------- properties file

    /** A properties file read once per [read]. */
    private class Properties(private val values: Map<String, String>) {
        operator fun get(key: String): String? = values[key]?.trim()

        fun int(key: String): Int = this[key]?.toIntOrNull() ?: 0
    }

    private fun readProperties(): Properties = runCatching {
        val props = java.util.Properties()
        val file = TermuxConstants.TERMUX_PROPERTIES_PRIMARY_FILE
        if (file.isFile) file.inputStream().use { props.load(it) }
        Properties(props.entries.associate { it.key.toString() to it.value.toString() })
    }.getOrDefault(Properties(emptyMap()))

    /**
     * Writes one `key=value` into `termux.properties`, preserving every other line.
     *
     * Read-modify-write rather than regenerating the file: it holds settings this app does not own —
     * `extra-keys`, for one — and rewriting it wholesale would silently delete them.
     */
    private fun writeProperty(key: String, value: String) {
        val file = TermuxConstants.TERMUX_PROPERTIES_PRIMARY_FILE
        file.parentFile?.mkdirs()

        val lines = if (file.isFile) {
            file.readLines().toMutableList()
        } else {
            mutableListOf("# Properties file for Termux Kotlin", "")
        }

        var replaced = false
        for (i in lines.indices) {
            val trimmed = lines[i].trim()
            if (trimmed.startsWith("#")) continue
            if (trimmed.substringBefore('=').trim() == key) {
                lines[i] = "$key=$value"
                replaced = true
                break
            }
        }
        if (!replaced) lines.add("$key=$value")

        file.writeText(lines.joinToString("\n") + "\n")
    }

    /** Writes the palette. A separate file from the properties, so it has its own function. */
    private fun writeColorsProperties(name: String, colors: Map<String, String>) {
        val file = TermuxConstants.TERMUX_COLOR_PROPERTIES_FILE
        file.parentFile?.mkdirs()
        file.writeText(
            buildString {
                appendLine("# Termux color scheme: $name")
                appendLine("# Generated by Termux Kotlin")
                appendLine()
                colors.forEach { (key, value) -> appendLine("$key=$value") }
            },
        )
    }

    // ----------------------------------------------------- selected scheme

    /** Cached so [read] can stay synchronous; primed by [loadSchemeName] when the screen opens. */
    @Volatile
    private var lastSchemeName: String? = null

    /** Loads the remembered palette name. Cheap and idempotent. */
    suspend fun loadSchemeName(): String = withContext(Dispatchers.IO) {
        lastSchemeName ?: runCatching {
            context.uiStateStore.data
                .catch { emit(emptyPreferences()) }
                .map { it[schemeNameKey] }
                .first()
        }.getOrNull()?.also { lastSchemeName = it } ?: TermuxSettings.Defaults.COLOR_SCHEME
    }

    /** Persists the chosen palette name. */
    suspend fun rememberSchemeName(name: String) {
        lastSchemeName = name
        runCatching { context.uiStateStore.edit { it[schemeNameKey] = name } }
    }
}
