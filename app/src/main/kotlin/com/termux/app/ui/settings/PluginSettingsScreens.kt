package com.termux.app.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.termux.R
import com.termux.app.ui.settings.components.SettingsCategory
import com.termux.app.ui.settings.components.SettingsSwitchItem
import com.termux.shared.logger.Logger
import com.termux.shared.termux.settings.preferences.TermuxAPIAppSharedPreferences
import com.termux.shared.termux.settings.preferences.TermuxFloatAppSharedPreferences
import com.termux.shared.termux.settings.preferences.TermuxTaskerAppSharedPreferences
import com.termux.shared.termux.settings.preferences.TermuxWidgetAppSharedPreferences

/**
 * The plugins page.
 *
 * The separate plugin apps — Termux:API, :Float, :Tasker, :Widget — each keep their own preferences
 * file, and only the ones actually installed have one. A group is shown when its app is present; a
 * group for an app that is not installed would offer a switch nothing reads.
 *
 * These controls are the ones `3b89c99a` ("remove unreachable legacy settings UI") deleted with the
 * XML preference fragments. They are rebuilt here in Compose, writing through the same plugin shared
 * preferences the fragments used, so the values land where the plugin apps read them.
 *
 * The log level is read and written through `TermuxXxxAppSharedPreferences`, which is the same store the
 * plugin apps themselves consult; nothing here goes through the settings DataStore.
 *
 * This app's *own* preferences are a different page — see [TermuxScreen]. Termux is not a plugin.
 */

/** Which plugin a screen configures. */
enum class PluginKind { API, FLOAT, TASKER, WIDGET }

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

    // The same row the Termux page uses. The two used to be an editable-looking dropdown field here and a
    // radio list on the language row, which is the inconsistency that made the settings screen feel
    // assembled from parts.
    LogLevelRow(
        level = level,
        onLevelChange = { value ->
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
