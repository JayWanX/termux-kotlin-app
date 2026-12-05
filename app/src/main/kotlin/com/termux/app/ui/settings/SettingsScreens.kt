package com.termux.app.ui.settings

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
import androidx.hilt.navigation.compose.hiltViewModel
import com.termux.R
import com.termux.app.ui.settings.components.SettingsCategory
import com.termux.app.ui.settings.components.SettingsClickableItem
import com.termux.app.ui.settings.components.SettingsDivider
import com.termux.app.ui.settings.components.SettingsDropdownItem
import com.termux.app.ui.settings.components.SettingsSwitchItem
import com.termux.app.ui.settings.data.BackKeyBehavior
import com.termux.app.ui.settings.data.CursorStyle
import com.termux.app.ui.settings.data.TermuxSettings
import com.termux.app.ui.settings.data.VolumeKeysBehavior

/**
 * The focused settings screens behind the six top-level entries.
 *
 * Each is one topic, one screen, with its own back arrow. There is no collapsible category and no
 * second settings screen.
 */

/** Terminal behaviour: the switches that change how the terminal itself responds. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TerminalScreen(
    viewModel: SettingsViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit,
) {
    val settings by viewModel.settings.collectAsState()
    

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_category_terminal)) },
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
        val current = settings
        if (current == null) {
            Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            TerminalSection(
                settings = current,
                searchQuery = "",
                onSoftKeyboardChange = viewModel::updateSoftKeyboard,
                onKeepScreenOnChange = viewModel::updateKeepScreenOn,
                onToolbarVisibleChange = viewModel::updateToolbarVisible,
                onBellChange = viewModel::updateBell,
                onVibrationChange = viewModel::updateVibration,
                onBackKeyBehaviorChange = viewModel::updateBackKeyBehavior,
                onVolumeKeysBehaviorChange = viewModel::updateVolumeKeysBehavior,
            )
        }
    }
}

/** Debugging: log level and the three notification switches. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebuggingScreen(
    viewModel: SettingsViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit,
) {
    val logLevel = remember { viewModel.logLevel() }
    val keyLogging = remember { viewModel.terminalViewKeyLogging() }
    val pluginErrors = remember { viewModel.pluginErrorNotifications() }
    val crashReports = remember { viewModel.crashReportNotifications() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.termux_debugging_preferences_title)) },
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
        SettingsCategory(
            title = stringResource(R.string.termux_logging_header),
            icon = Icons.Default.BugReport,
        ) {
            SettingsDropdownItem(
                title = stringResource(R.string.termux_log_level_title),
                selectedValue = logLevel,
                options = (0..6).toList(),
                onValueChange = { viewModel.setLogLevel(it) },
                optionLabel = { "Level $it" },
            )
        }
        SettingsCategory(
            title = stringResource(R.string.termux_debugging_preferences_title),
            icon = Icons.Default.Notifications,
        ) {
            SettingsSwitchItem(
                title = stringResource(R.string.termux_terminal_view_key_logging_enabled_title),
                description = stringResource(R.string.termux_terminal_view_key_logging_enabled_on),
                checked = keyLogging,
                onCheckedChange = { viewModel.setTerminalViewKeyLogging(it) },
            )
            SettingsSwitchItem(
                title = stringResource(R.string.termux_plugin_error_notifications_enabled_title),
                description = stringResource(R.string.termux_plugin_error_notifications_enabled_on),
                checked = pluginErrors,
                onCheckedChange = { viewModel.setPluginErrorNotifications(it) },
            )
            SettingsSwitchItem(
                title = stringResource(R.string.termux_crash_report_notifications_enabled_title),
                description = stringResource(R.string.termux_crash_report_notifications_enabled_on),
                checked = crashReports,
                onCheckedChange = { viewModel.setCrashReportNotifications(it) },
            )
        }
    }
}

/** About: version and the diagnostics report. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    onNavigateBack: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.about_preference_title)) },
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
        SettingsCategory(
            title = stringResource(R.string.about_preference_title),
            icon = Icons.Default.Info,
        ) {
            SettingsClickableItem(
                title = stringResource(R.string.settings_version),
                value = "1.0.0",
                onClick = {},
            )
            SettingsDivider()
            SettingsClickableItem(
                title = stringResource(R.string.settings_open_app_settings),
                description = stringResource(R.string.settings_open_app_settings_description),
                onClick = {
                    com.termux.shared.activity.ActivityUtils.startActivity(
                        context,
                        android.content.Intent(context, com.termux.shared.activities.ReportActivity::class.java),
                    )
                },
                icon = Icons.Default.ReportProblem,
            )
        }
    }
}

/** Language: the in-app language picker. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguageScreen(
    onNavigateBack: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val entries = remember {
        context.resources.getStringArray(R.array.app_language_entries).toList()
    }
    val values = remember {
        context.resources.getStringArray(R.array.app_language_values).toList()
    }
    var selected by remember {
        mutableStateOf(
            com.termux.app.locale.AppLocaleManager.getSelectedTag(context),
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_category_language)) },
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
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
            entries.indices.forEach { index ->
                item {
                    SettingsClickableItem(
                        title = entries[index],
                        value = if (values[index] == selected) {
                            stringResource(R.string.action_selected)
                        } else {
                            ""
                        },
                        onClick = {
                            selected = values[index]
                            com.termux.app.locale.AppLocaleManager.setSelectedTag(context, values[index])
                        },
                        icon = Icons.Default.CheckCircle,
                    )
                }
            }
        }
    }
}

/**
 * Assistant: the configuration of the optional AI helper.
 *
 * Reached by class name because the layering rule is that deleting `com.termux.app.ai` leaves a working
 * app. If the section is absent the screen still opens with an explanatory placeholder rather than
 * crashing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssistantScreen(
    onNavigateBack: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val section = remember {
        OptionalSettingsSections.load(OptionalSettingsSections.ASSISTANT, context)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.assistant_preferences_title)) },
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
        if (section == null) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(R.string.assistant_preferences_summary),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Surface(modifier = Modifier.fillMaxSize().padding(padding)) {
                section.Content("")
            }
        }
    }
}
