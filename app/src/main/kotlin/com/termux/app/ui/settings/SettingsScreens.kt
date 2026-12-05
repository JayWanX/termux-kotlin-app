package com.termux.app.ui.settings

import android.app.Activity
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
import com.termux.app.ui.settings.components.SettingsDropdownItem
import com.termux.app.ui.settings.components.SettingsSwitchItem

/**
 * The focused settings screens behind the six top-level entries.
 *
 * Each is one topic, one screen, with its own back arrow. Every value these screens show comes from
 * [SettingsViewModel.settings] — the one flow the whole app reads settings through — rather than from a
 * `remember { viewModel.someGetter() }`. A cached read is a switch that never moves after the first tap,
 * and the debugging screen shipped exactly that bug for one commit.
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
                onMarginsChanged = { h, v -> viewModel.updateTerminalMargins(h, v) },
                onToolbarHeightChanged = { viewModel.setToolbarHeightScaleFactor(it) },
                onExtraKeysCapsChanged = { viewModel.setExtraKeysTextAllCaps(it) },
                modifier = Modifier.padding(padding),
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
    val settings by viewModel.settings.collectAsState()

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
        val current = settings
        if (current == null) {
            Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    SettingsCategory(
                        title = stringResource(R.string.termux_logging_header),
                        icon = Icons.Default.BugReport,
                    ) {
                        SettingsDropdownItem(
                            title = stringResource(R.string.termux_log_level_title),
                            selectedValue = current.logLevel,
                            options = (0..6).toList(),
                            onValueChange = { viewModel.setLogLevel(it) },
                            optionLabel = { "Level $it" },
                        )
                    }
                }
                item {
                    SettingsCategory(
                        title = stringResource(R.string.termux_debugging_preferences_title),
                        icon = Icons.Default.Notifications,
                    ) {
                        SettingsSwitchItem(
                            title = stringResource(R.string.termux_terminal_view_key_logging_enabled_title),
                            description = stringResource(R.string.termux_terminal_view_key_logging_enabled_on),
                            checked = current.terminalViewKeyLogging,
                            onCheckedChange = { viewModel.setTerminalViewKeyLogging(it) },
                        )
                        SettingsSwitchItem(
                            title = stringResource(R.string.termux_plugin_error_notifications_enabled_title),
                            description = stringResource(R.string.termux_plugin_error_notifications_enabled_on),
                            checked = current.pluginErrorNotifications,
                            onCheckedChange = { viewModel.setPluginErrorNotifications(it) },
                        )
                        SettingsSwitchItem(
                            title = stringResource(R.string.termux_crash_report_notifications_enabled_title),
                            description = stringResource(R.string.termux_crash_report_notifications_enabled_on),
                            checked = current.crashReportNotifications,
                            onCheckedChange = { viewModel.setCrashReportNotifications(it) },
                        )
                    }
                }
            }
        }
    }
}

/**
 * About: the version and where the app lives.
 *
 * This used to fire a bare Intent at `ReportActivity`, which reads a serialized `ReportInfo` from its
 * extras and calls `finish()` immediately when there is none — so the row opened and closed a window.
 * Building that object needs the whole markdown report machinery; showing the identity inline is what
 * this screen actually needs, and it cannot silently do nothing.
 */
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
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SettingsCategory(
                    title = stringResource(R.string.about_preference_title),
                    icon = Icons.Default.Info,
                ) {
                    SettingsClickableItem(
                        title = stringResource(R.string.settings_version),
                        value = "1.0.0",
                        onClick = {},
                    )
                    SettingsClickableItem(
                        title = stringResource(R.string.settings_category_app),
                        value = context.packageName,
                        onClick = {},
                    )
                }
            }
        }
    }
}

/**
 * Language: the in-app picker.
 *
 * Writing the preference is not enough. This activity resolved its resources in `attachBaseContext`, so the
 * strings already on screen stay in the old language; only a fresh instance reads the new configuration.
 * The old preference screen recreated the activity for exactly this reason, and this one did not — a change
 * that looked applied and was not.
 */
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
    val selected = remember {
        mutableStateOf(com.termux.app.locale.AppLocaleManager.getSelectedTag(context))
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
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            entries.forEachIndexed { index, label ->
                item(key = values[index]) {
                    SettingsClickableItem(
                        title = label,
                        value = if (values[index] == selected.value) {
                            stringResource(R.string.action_selected)
                        } else {
                            ""
                        },
                        onClick = {
                            selected.value = values[index]
                            com.termux.app.locale.AppLocaleManager.setSelectedTag(context, values[index])
                            // Deferred by a frame, as the preference screen did: recreating underneath the
                            // composition that requested it tears the window down mid-tap.
                            (context as? Activity)?.window?.decorView?.post { (context as? Activity)?.recreate() }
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