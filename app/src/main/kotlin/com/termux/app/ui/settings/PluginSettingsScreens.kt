package com.termux.app.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.termux.R
import com.termux.app.ui.settings.components.SettingsCategory
import com.termux.app.ui.settings.components.SettingsClickableItem
import com.termux.app.ui.settings.components.SettingsDropdownItem
import com.termux.app.ui.settings.components.SettingsSwitchItem
import com.termux.shared.logger.Logger
import com.termux.shared.termux.settings.preferences.TermuxAPIAppSharedPreferences
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences
import com.termux.shared.termux.settings.preferences.TermuxFloatAppSharedPreferences
import com.termux.shared.termux.settings.preferences.TermuxTaskerAppSharedPreferences
import com.termux.shared.termux.settings.preferences.TermuxWidgetAppSharedPreferences

/**
 * The plugins hub and the per-plugin screens.
 *
 * Three levels, exactly as the user described: the main settings page has one *Plugins* row, that row
 * lists one entry per plugin, and each plugin entry opens a screen whose controls are all laid out flat.
 *
 * These controls are the ones `3b89c99a` ("remove unreachable legacy settings UI") deleted with the
 * XML preference fragments — 797 lines of switches the terminal still honours. They are rebuilt here in
 * Compose, writing through the same `TermuxAppSharedPreferences` / plugin shared preferences the
 * fragments used, so the values land where the terminal reads them.
 *
 * The plugin log level is read and written through `TermuxXxxAppSharedPreferences`, which is the same
 * store the plugin apps themselves consult; nothing here goes through the settings DataStore.
 */

/** Which plugin a screen configures. */
enum class PluginKind { API, FLOAT, TASKER, WIDGET }

/** The single row on the main settings page that opens [PluginsScreen]. */
@Composable
fun PluginsEntry(onOpen: () -> Unit) {
    SettingsCategory(
        title = stringResource(R.string.settings_category_plugins),
        icon = Icons.Default.Extension,
        initiallyExpanded = true,
        expandable = false,
    ) {
        SettingsClickableItem(
            title = stringResource(R.string.settings_category_plugins),
            description = stringResource(R.string.settings_category_plugins_description),
            onClick = onOpen,
        )
    }
}

/**
 * The Plugins page: every plugin's settings, laid out flat.
 *
 * One group per plugin, expanded, with the log level (and the one key-logging switch Termux:Float
 * exposes). There is no third level: the row list in front of each plugin's few switches was a menu,
 * not settings, and it cost a tap for nothing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginsScreen(
    onNavigateBack: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current

    // Resolved once, outside the list scope: these read a preferences file, and the answer does not
    // change while the page is open.
    val hasFloat = remember(context) {
        runCatching { TermuxFloatAppSharedPreferences.build(context, false) }.getOrNull() != null
    }
    val hasTasker = remember(context) {
        runCatching { TermuxTaskerAppSharedPreferences.build(context, false) }.getOrNull() != null
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_category_plugins)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Termux:API is built into this app, so its settings always exist.
            item { PluginGroup(PluginKind.API, context) }

            // Termux:Float and Termux:Tasker are separate installed apps; their settings exist only
            // when the app does, because writing them otherwise would be a file nothing reads.
            if (hasFloat) {
                item { PluginGroup(PluginKind.FLOAT, context) }
                item { FloatKeyLogging(context) }
            }
            if (hasTasker) {
                item { PluginGroup(PluginKind.TASKER, context) }
            }
            // Termux:Widget is built in, like Termux:API.
            item { PluginGroup(PluginKind.WIDGET, context) }
        }
    }
}

/** One plugin's group of settings, expanded. */
@Composable
private fun PluginGroup(kind: PluginKind, context: Context) {
    val title = when (kind) {
        PluginKind.API -> stringResource(R.string.termux_api_preferences_title)
        PluginKind.FLOAT -> stringResource(R.string.termux_float_preferences_title)
        PluginKind.TASKER -> stringResource(R.string.termux_tasker_preferences_title)
        PluginKind.WIDGET -> stringResource(R.string.termux_widget_preferences_title)
    }
    SettingsCategory(
        title = title,
        icon = Icons.Default.Extension,
        expandable = false,
    ) {
        PluginLogLevel(kind = kind, context = context)
    }
}

@Composable
private fun PluginLogLevel(kind: PluginKind, context: Context) {
    // One instance per plugin, held across recompositions: building it re-reads a preferences file.
    val prefs = remember(kind) {
        runCatching {
            when (kind) {
                PluginKind.API -> TermuxAPIAppSharedPreferences.build(context, false)
                PluginKind.FLOAT -> TermuxFloatAppSharedPreferences.build(context, false)
                PluginKind.TASKER -> TermuxTaskerAppSharedPreferences.build(context, false)
                PluginKind.WIDGET -> TermuxWidgetAppSharedPreferences.build(context, false)
            }
        }.getOrNull()
    } ?: return

    var level by remember(kind) {
        mutableStateOf(
            runCatching {
                when (kind) {
                    PluginKind.API -> (prefs as TermuxAPIAppSharedPreferences).getLogLevel(false)
                    PluginKind.FLOAT -> (prefs as TermuxFloatAppSharedPreferences).getLogLevel(false)
                    PluginKind.TASKER -> (prefs as TermuxTaskerAppSharedPreferences).getLogLevel(false)
                    PluginKind.WIDGET -> (prefs as TermuxWidgetAppSharedPreferences).getLogLevel(false)
                }
            }.getOrDefault(Logger.DEFAULT_LOG_LEVEL),
        )
    }

    val levels = remember { Logger.getLogLevelsArray().map { it.toString().toInt() } }
    SettingsDropdownItem(
        title = stringResource(R.string.termux_log_level_title),
        selectedValue = level,
        options = levels,
        onValueChange = { value ->
            level = value
            runCatching {
                when (kind) {
                    PluginKind.API -> (prefs as TermuxAPIAppSharedPreferences).setLogLevel(context, value, true)
                    PluginKind.FLOAT -> (prefs as TermuxFloatAppSharedPreferences).setLogLevel(context, value, true)
                    PluginKind.TASKER -> (prefs as TermuxTaskerAppSharedPreferences).setLogLevel(context, value, true)
                    PluginKind.WIDGET -> (prefs as TermuxWidgetAppSharedPreferences).setLogLevel(context, value, true)
                }
            }.onFailure {
                Logger.logError("PluginScreen", "could not write log level for $kind: ${it.message}")
            }
        },
        optionLabel = { value ->
            // Upstream resolves these labels from the logger so the names match logcat.
            runCatching {
                Logger.getLogLevelLabelsArray(
                    context,
                    arrayOf(value.toString()),
                    true,
                )?.firstOrNull()?.toString()
            }.getOrNull() ?: "Level $value"
        },
    )
}

@Composable
private fun FloatKeyLogging(context: Context) {
    val prefs = remember { runCatching { TermuxFloatAppSharedPreferences.build(context, false) }.getOrNull() }
        ?: return
    var enabled by remember { mutableStateOf(runCatching { prefs.isTerminalViewKeyLoggingEnabled(false) }.getOrDefault(false)) }

    SettingsSwitchItem(
        title = stringResource(R.string.termux_terminal_view_key_logging_enabled_title),
        description = stringResource(
            if (enabled) R.string.termux_terminal_view_key_logging_enabled_on
            else R.string.termux_terminal_view_key_logging_enabled_off,
        ),
        checked = enabled,
        onCheckedChange = { value ->
            enabled = value
            runCatching { prefs.setTerminalViewKeyLoggingEnabled(value, true) }
        },
    )
}

/**
 * The Termux page: every setting of this app's own preferences, laid out flat.
 *
 * 606ffde nested these three groups behind separate screens. That is the extra click the user objected
 * to: the row list was a second menu, not a page of settings. All three groups are drawn here instead,
 * expanded, with the same headings the old screens carried.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TermuxScreen(
    onNavigateBack: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { runCatching { TermuxAppSharedPreferences.build(context, true) }.getOrNull() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.termux_preferences_title)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        if (prefs == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.termux_preferences_summary))
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SettingsCategory(
                    title = stringResource(R.string.termux_logging_header),
                    icon = Icons.Default.BugReport,
                    expandable = false,
                ) {
                    TermuxLogLevel(context = context, prefs = prefs)
                    SettingsSwitchItem(
                        title = stringResource(R.string.termux_terminal_view_key_logging_enabled_title),
                        description = stringResource(R.string.termux_terminal_view_key_logging_enabled_on),
                        checked = runCatching { prefs.isTerminalViewKeyLoggingEnabled() }.getOrDefault(false),
                        onCheckedChange = { runCatching { prefs.setTerminalViewKeyLoggingEnabled(it) } },
                    )
                    SettingsSwitchItem(
                        title = stringResource(R.string.termux_plugin_error_notifications_enabled_title),
                        description = stringResource(R.string.termux_plugin_error_notifications_enabled_on),
                        checked = runCatching { prefs.arePluginErrorNotificationsEnabled(false) }.getOrDefault(true),
                        onCheckedChange = { runCatching { prefs.setPluginErrorNotificationsEnabled(it) } },
                    )
                    SettingsSwitchItem(
                        title = stringResource(R.string.termux_crash_report_notifications_enabled_title),
                        description = stringResource(R.string.termux_crash_report_notifications_enabled_on),
                        checked = runCatching { prefs.areCrashReportNotificationsEnabled(false) }.getOrDefault(true),
                        onCheckedChange = { runCatching { prefs.setCrashReportNotificationsEnabled(it) } },
                    )
                }
            }

            item {
                SettingsCategory(
                    title = stringResource(R.string.termux_keyboard_header),
                    icon = Icons.Default.Keyboard,
                    expandable = false,
                ) {
                    SettingsSwitchItem(
                        title = stringResource(R.string.termux_soft_keyboard_enabled_title),
                        description = stringResource(R.string.termux_soft_keyboard_enabled_on),
                        checked = runCatching { prefs.isSoftKeyboardEnabled() }.getOrDefault(true),
                        onCheckedChange = { runCatching { prefs.setSoftKeyboardEnabled(it) } },
                    )
                    SettingsSwitchItem(
                        title = stringResource(R.string.termux_soft_keyboard_enabled_only_if_no_hardware_title),
                        description = stringResource(R.string.termux_soft_keyboard_enabled_only_if_no_hardware_on),
                        checked = runCatching { prefs.isSoftKeyboardEnabledOnlyIfNoHardware() }.getOrDefault(false),
                        onCheckedChange = { runCatching { prefs.setSoftKeyboardEnabledOnlyIfNoHardware(it) } },
                    )
                }
            }

            item {
                SettingsCategory(
                    title = stringResource(R.string.termux_terminal_view_view_header),
                    icon = Icons.Default.Visibility,
                    expandable = false,
                ) {
                    SettingsSwitchItem(
                        title = stringResource(R.string.termux_terminal_view_terminal_margin_adjustment_title),
                        description = stringResource(R.string.termux_terminal_view_terminal_margin_adjustment_on),
                        checked = runCatching { prefs.isTerminalMarginAdjustmentEnabled() }.getOrDefault(false),
                        onCheckedChange = { runCatching { prefs.setTerminalMarginAdjustment(it) } },
                    )
                }
            }
        }
    }
}

/** The Termux app's own log level, with the labels the logger uses. */
@Composable
private fun TermuxLogLevel(context: Context, prefs: TermuxAppSharedPreferences) {
    var level by remember {
        mutableStateOf(runCatching { prefs.getLogLevel() }.getOrDefault(Logger.DEFAULT_LOG_LEVEL))
    }
    val levels = remember { Logger.getLogLevelsArray().map { it.toString().toInt() } }

    SettingsDropdownItem(
        title = stringResource(R.string.termux_log_level_title),
        selectedValue = level,
        options = levels,
        onValueChange = {
            level = it
            runCatching { prefs.setLogLevel(context, it) }
        },
        optionLabel = { value ->
            runCatching {
                Logger.getLogLevelLabelsArray(
                    context,
                    arrayOf(value.toString()),
                    true,
                )?.firstOrNull()?.toString()
            }.getOrNull() ?: "Level $value"
        },
    )
}
