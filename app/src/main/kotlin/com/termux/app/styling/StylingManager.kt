package com.termux.app.styling

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.termux.shared.logger.Logger
import com.termux.shared.termux.TermuxConstants
import com.termux.shared.termux.settings.properties.TermuxPropertyConstants as PropertyConstants
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Central manager for terminal styling.
 * 
 * Manages color schemes, fonts, and other terminal appearance settings.
 * Integrates with the terminal emulator to apply changes.
 */

private val Context.stylingDataStore: DataStore<Preferences> by preferencesDataStore(name = "termux_styling")

@Singleton
class StylingManager @Inject constructor(
    private val context: Context,
    private val fontManager: FontManager
) {
    companion object {
        private const val LOG_TAG = "StylingManager"
        private const val COLORS_FILE = "/data/data/com.termux/files/home/.termux/colors.properties"
        private const val CUSTOM_SCHEMES_DIR = "/data/data/com.termux/files/home/.termux/colors"
        
        // Preference keys
        private val KEY_CURRENT_SCHEME = stringPreferencesKey("current_color_scheme")
        private val KEY_CURRENT_FONT = stringPreferencesKey("current_font")
        private val KEY_FONT_SIZE = intPreferencesKey("font_size")
        private val KEY_CURSOR_BLINK = booleanPreferencesKey("cursor_blink")
        private val KEY_CURSOR_STYLE = stringPreferencesKey("cursor_style")
        private val KEY_BELL_ENABLED = booleanPreferencesKey("bell_enabled")
        private val KEY_VIBRATE_ON_BELL = booleanPreferencesKey("vibrate_on_bell")
        
        const val DEFAULT_FONT_SIZE = 14
        const val MIN_FONT_SIZE = 6
        const val MAX_FONT_SIZE = 42

        /**
         * Blink period written to `terminal-cursor-blink-rate` when blinking is on.
         *
         * Must stay inside [com.termux.view.TerminalView.TERMINAL_CURSOR_BLINK_RATE_MIN]..MAX (100..2000):
         * the renderer disables blinking for any value outside that range, so a typo here would reproduce
         * the very bug this setting had.
         */
        const val CURSOR_BLINK_RATE_MS = 500
    }
    
    private val dataStore = context.stylingDataStore
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }
    
    // Current applied settings
    private var _currentScheme: ColorScheme = BuiltInColorSchemes.Default
    private var _currentFont: Typeface = Typeface.MONOSPACE
    
    // Listeners for style changes
    private val styleChangeListeners = mutableListOf<StyleChangeListener>()
    
    /**
     * Interface for style change notifications.
     */
    interface StyleChangeListener {
        fun onColorSchemeChanged(scheme: ColorScheme)
        fun onFontChanged(font: Typeface, name: String)
        fun onFontSizeChanged(size: Int)
        fun onSettingsChanged()
    }
    
    // DataStore flows
    val currentSchemeName: Flow<String> = dataStore.data.map { 
        it[KEY_CURRENT_SCHEME] ?: "Default" 
    }
    
    val currentFontName: Flow<String> = dataStore.data.map { 
        it[KEY_CURRENT_FONT] ?: FontManager.DEFAULT_FONT_NAME 
    }
    
    val fontSize: Flow<Int> = dataStore.data.map { 
        it[KEY_FONT_SIZE] ?: DEFAULT_FONT_SIZE 
    }
    
    val cursorBlink: Flow<Boolean> = dataStore.data.map { 
        it[KEY_CURSOR_BLINK] ?: true 
    }
    
    val cursorStyle: Flow<String> = dataStore.data.map { 
        it[KEY_CURSOR_STYLE] ?: "block" 
    }
    
    val bellEnabled: Flow<Boolean> = dataStore.data.map { 
        it[KEY_BELL_ENABLED] ?: true 
    }
    
    val vibrateOnBell: Flow<Boolean> = dataStore.data.map { 
        it[KEY_VIBRATE_ON_BELL] ?: true 
    }
    
    /**
     * Initialize styling manager.
     */
    suspend fun initialize() {
        // Load saved scheme
        val schemeName = dataStore.data.first()[KEY_CURRENT_SCHEME] ?: "Default"
        _currentScheme = getColorScheme(schemeName) ?: BuiltInColorSchemes.Default
        
        // Load saved font
        val fontName = dataStore.data.first()[KEY_CURRENT_FONT] ?: FontManager.DEFAULT_FONT_NAME
        _currentFont = fontManager.loadFont(fontName)

        // Keep termux.properties in sync with the saved cursor style so the
        // terminal renders the shape the user selected in Style settings.
        val savedCursorStyle = dataStore.data.first()[KEY_CURSOR_STYLE]
        if (!savedCursorStyle.isNullOrEmpty()) {
            writeTerminalPropertiesValue(PropertyConstants.KEY_TERMINAL_CURSOR_STYLE, savedCursorStyle)
        }
        
        Logger.logInfo(LOG_TAG, "Styling initialized: scheme=$schemeName, font=$fontName")
    }
    
    /**
     * Get current color scheme.
     */
    fun getCurrentScheme(): ColorScheme = _currentScheme
    
    /**
     * Get current font.
     */
    fun getCurrentFont(): Typeface = _currentFont
    
    /**
     * Get all available color schemes.
     */
    fun getAvailableSchemes(): List<ColorScheme> {
        val schemes = mutableListOf<ColorScheme>()
        
        // Add built-in schemes
        schemes.addAll(BuiltInColorSchemes.getAll())
        
        // Add custom schemes from ~/.termux/colors/
        schemes.addAll(loadCustomSchemes())
        
        return schemes
    }
    
    /**
     * Load custom color schemes from directory.
     */
    private fun loadCustomSchemes(): List<ColorScheme> {
        val schemes = mutableListOf<ColorScheme>()
        val customDir = File(CUSTOM_SCHEMES_DIR)
        
        if (customDir.exists() && customDir.isDirectory) {
            customDir.listFiles()
                ?.filter { it.isFile && it.name.endsWith(".json") }
                ?.forEach { file ->
                    try {
                        val scheme = json.decodeFromString<ColorScheme>(file.readText())
                        schemes.add(scheme)
                    } catch (e: Exception) {
                        Logger.logWarn(LOG_TAG, "Failed to load color scheme: ${file.name}")
                    }
                }
        }
        
        return schemes
    }
    
    /**
     * Get a color scheme by name.
     */
    fun getColorScheme(name: String): ColorScheme? {
        // Check built-in first
        BuiltInColorSchemes.getByName(name)?.let { return it }
        
        // Check custom schemes
        return loadCustomSchemes().find { it.name.equals(name, ignoreCase = true) }
    }
    
    /**
     * Set the current color scheme.
     *
     * Writing `colors.properties` is not enough on its own: the terminal reads that file once when it
     * loads and keeps the palette in memory, so a running session kept the old colours until the app was
     * restarted. The broadcast is what makes the change visible immediately — it reaches
     * [TermuxActivity], which reloads its properties and re-applies the file.
     */
    suspend fun setColorScheme(scheme: ColorScheme) {
        _currentScheme = scheme

        // Save to preferences
        dataStore.edit { it[KEY_CURRENT_SCHEME] = scheme.name }

        // Write to colors.properties for terminal
        writeColorsFile(scheme)

        // Make the running terminal pick it up without a restart.
        notifyTermuxActivityStyleChanged()

        // Notify listeners
        styleChangeListeners.forEach { it.onColorSchemeChanged(scheme) }

        Logger.logInfo(LOG_TAG, "Color scheme changed to: ${scheme.name}")
    }
    
    /**
     * Set the current color scheme by name.
     */
    suspend fun setColorScheme(name: String): Boolean {
        val scheme = getColorScheme(name) ?: return false
        setColorScheme(scheme)
        return true
    }
    
    /**
     * Set the current font.
     *
     * The font is a terminal property rather than a DataStore value the renderer reads, so the same
     * broadcast that makes a colour change visible is what makes the font take effect on a running terminal.
     */
    suspend fun setFont(name: String) {
        _currentFont = fontManager.setFont(name)

        // Save to preferences
        dataStore.edit { it[KEY_CURRENT_FONT] = name }

        // Make the running terminal reload its typeface.
        notifyTermuxActivityStyleChanged()

        // Notify listeners
        styleChangeListeners.forEach { it.onFontChanged(_currentFont, name) }

        Logger.logInfo(LOG_TAG, "Font changed to: $name")
    }
    
    /**
     * Set font size.
     */
    suspend fun setFontSize(size: Int) {
        val clampedSize = size.coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE)
        dataStore.edit { it[KEY_FONT_SIZE] = clampedSize }
        styleChangeListeners.forEach { it.onFontSizeChanged(clampedSize) }
    }
    
    /**
     * Set cursor blink.
     *
     * The renderer does not read a boolean; it reads a blink *rate* from `termux.properties`, where `0`
     * disables blinking entirely. Writing only the DataStore value here is what made this switch inert: the
     * preference was saved and nothing ever looked at it, because the terminal reads
     * `terminal-cursor-blink-rate` from the properties file.
     *
     * [CURSOR_BLINK_RATE_MS] sits inside `TERMINAL_CURSOR_BLINK_RATE_MIN..MAX` (100..2000). Outside that
     * range the renderer silently disables blinking, which would look exactly like the bug being fixed.
     */
    suspend fun setCursorBlink(enabled: Boolean) {
        dataStore.edit { it[KEY_CURSOR_BLINK] = enabled }
        writeTerminalPropertiesValue(
            PropertyConstants.KEY_TERMINAL_CURSOR_BLINK_RATE,
            if (enabled) CURSOR_BLINK_RATE_MS.toString() else "0",
        )
        notifyTermuxActivityStyleChanged()
        styleChangeListeners.forEach { it.onSettingsChanged() }
        Logger.logInfo(LOG_TAG, "Cursor blink set to $enabled")
    }

    /**
     * Set cursor style (block, underline, bar).
     *
     * The terminal reads the cursor style from termux.properties, so the value
     * must be written there and the activity notified to reload the properties,
     * otherwise the change would never reach the renderer.
     */
    suspend fun setCursorStyle(style: String) {
        dataStore.edit { it[KEY_CURSOR_STYLE] = style }
        writeTerminalPropertiesValue(PropertyConstants.KEY_TERMINAL_CURSOR_STYLE, style)
        notifyTermuxActivityStyleChanged()
        styleChangeListeners.forEach { it.onSettingsChanged() }
    }
    
    /**
     * Set bell enabled.
     */
    suspend fun setBellEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_BELL_ENABLED] = enabled }
        styleChangeListeners.forEach { it.onSettingsChanged() }
    }
    
    /**
     * Set vibrate on bell.
     */
    suspend fun setVibrateOnBell(enabled: Boolean) {
        dataStore.edit { it[KEY_VIBRATE_ON_BELL] = enabled }
        styleChangeListeners.forEach { it.onSettingsChanged() }
    }
    
    /**
     * Write colors.properties file for terminal.
     */
    private fun writeColorsFile(scheme: ColorScheme) {
        try {
            val file = File(COLORS_FILE)
            file.parentFile?.mkdirs()
            
            val content = buildString {
                appendLine("# Termux color scheme: ${scheme.name}")
                appendLine("# Generated by Termux Styling")
                appendLine()
                appendLine("foreground=${ColorScheme.toHex(scheme.foreground)}")
                appendLine("background=${ColorScheme.toHex(scheme.background)}")
                appendLine("cursor=${ColorScheme.toHex(scheme.cursor)}")
                appendLine()
                for (i in 0..15) {
                    appendLine("color$i=${ColorScheme.toHex(scheme.getColor(i))}")
                }
            }
            
            file.writeText(content)
            Logger.logDebug(LOG_TAG, "Wrote colors.properties")
            
        } catch (e: Exception) {
            Logger.logError(LOG_TAG, "Failed to write colors.properties: ${e.message}")
        }
    }
    
    /**
     * Write a single `key=value` entry into termux.properties, preserving all
     * other lines. Existing keys are replaced in place.
     */
    private fun writeTerminalPropertiesValue(key: String, value: String) {
        try {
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
            Logger.logDebug(LOG_TAG, "Wrote $key=$value to termux.properties")
        } catch (e: Exception) {
            Logger.logError(LOG_TAG, "Failed to write $key to termux.properties: ${e.message}")
        }
    }

    /**
     * Ask the running TermuxActivity to reload its style properties so that
     * changes take effect immediately.
     */
    private fun notifyTermuxActivityStyleChanged() {
        try {
            val intent = Intent(TermuxConstants.TERMUX_APP.TERMUX_ACTIVITY.ACTION_RELOAD_STYLE)
            intent.putExtra(TermuxConstants.TERMUX_APP.TERMUX_ACTIVITY.EXTRA_RECREATE_ACTIVITY, false)
            context.sendBroadcast(intent)
        } catch (e: Exception) {
            Logger.logError(LOG_TAG, "Failed to broadcast style reload: ${e.message}")
        }
    }

    /**
     * Save a custom color scheme.
     */
    fun saveCustomScheme(scheme: ColorScheme): Boolean {
        return try {
            val customDir = File(CUSTOM_SCHEMES_DIR)
            if (!customDir.exists()) {
                customDir.mkdirs()
            }
            
            val file = File(customDir, "${scheme.name.lowercase().replace(" ", "_")}.json")
            file.writeText(json.encodeToString(scheme))
            
            Logger.logInfo(LOG_TAG, "Saved custom scheme: ${scheme.name}")
            true
        } catch (e: Exception) {
            Logger.logError(LOG_TAG, "Failed to save custom scheme: ${e.message}")
            false
        }
    }
    
    /**
     * Delete a custom color scheme.
     */
    fun deleteCustomScheme(name: String): Boolean {
        val customDir = File(CUSTOM_SCHEMES_DIR)
        val file = File(customDir, "${name.lowercase().replace(" ", "_")}.json")
        
        return if (file.exists()) {
            file.delete()
            Logger.logInfo(LOG_TAG, "Deleted custom scheme: $name")
            true
        } else {
            false
        }
    }
    
    /**
     * Get current settings as a data class.
     */
    suspend fun getCurrentSettings(): StylingSettings {
        val prefs = dataStore.data.first()
        return StylingSettings(
            schemeName = prefs[KEY_CURRENT_SCHEME] ?: "Default",
            fontName = prefs[KEY_CURRENT_FONT] ?: "default",
            fontSize = prefs[KEY_FONT_SIZE] ?: DEFAULT_FONT_SIZE,
            cursorBlink = prefs[KEY_CURSOR_BLINK] ?: true,
            cursorStyle = prefs[KEY_CURSOR_STYLE] ?: "block",
            bellEnabled = prefs[KEY_BELL_ENABLED] ?: true,
            vibrateOnBell = prefs[KEY_VIBRATE_ON_BELL] ?: true
        )
    }
    
    /**
     * Add a style change listener.
     */
    fun addStyleChangeListener(listener: StyleChangeListener) {
        styleChangeListeners.add(listener)
    }
    
    /**
     * Remove a style change listener.
     */
    fun removeStyleChangeListener(listener: StyleChangeListener) {
        styleChangeListeners.remove(listener)
    }
    
    /**
     * Get available fonts.
     */
    fun getAvailableFonts(): List<FontManager.FontInfo> = fontManager.getAvailableFonts()
}

/**
 * Current styling settings.
 */
data class StylingSettings(
    val schemeName: String,
    val fontName: String,
    val fontSize: Int,
    val cursorBlink: Boolean,
    val cursorStyle: String,
    val bellEnabled: Boolean,
    val vibrateOnBell: Boolean
)
