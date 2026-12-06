package com.termux.app.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.termux.R
import com.termux.app.ui.settings.components.SettingsCategory
import com.termux.app.ui.settings.components.SettingsChoiceItem
import com.termux.app.ui.settings.components.SettingsSwitchItem
import com.termux.shared.logger.Logger

/**
 * The Termux page: every setting of this app's own preferences, laid out flat.
 *
 * 606ffde nested these three groups behind separate screens. That is the extra click the user objected
 * to: the row list was a second menu, not a page of settings. All three groups are drawn here instead,
 * expanded, with the same headings the old screens carried.
 *
 * **Every row reads from [SettingsViewModel.settings].** The first version of this page built
 * `TermuxAppSharedPreferences` directly and read each switch inline — `checked = prefs.isSoftKeyboardEnabled()`
 * — with no state and no `remember`. The write reached the file, but nothing in the composition
 * depended on it, so the row was redrawn from the same call and showed the value it had when the page
 * opened. That is the "nothing on the Termux page responds to a tap" report: the settings were being
 * saved the whole time, they just never came back.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TermuxScreen(
    onNavigateBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsState()

    TermuxScreenContent(
        settings = settings,
        onNavigateBack = onNavigateBack,
        onSoftKeyboardChange = viewModel::updateSoftKeyboard,
        onSoftKeyboardOnlyIfNoHardwareChange = viewModel::setSoftKeyboardEnabledOnlyIfNoHardware,
        onMarginAdjustmentChange = viewModel::setTerminalMarginAdjustment,
        onLogLevelChange = viewModel::setLogLevel,
        onKeyLoggingChange = viewModel::setTerminalViewKeyLogging,
        onPluginErrorNotificationsChange = viewModel::setPluginErrorNotifications,
        onCrashReportNotificationsChange = viewModel::setCrashReportNotifications,
    )
}

/**
 * The page without the ViewModel, so it can be composed against a fixed snapshot in a screenshot test.
 *
 * [settings] is nullable because the store's flow starts null before its first emission; the page shows
 * a spinner rather than a list of switches reading as "off".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TermuxScreenContent(
    settings: com.termux.app.ui.settings.data.TermuxSettings?,
    onNavigateBack: () -> Unit,
    onSoftKeyboardChange: (Boolean) -> Unit = {},
    onSoftKeyboardOnlyIfNoHardwareChange: (Boolean) -> Unit = {},
    onMarginAdjustmentChange: (Boolean) -> Unit = {},
    onLogLevelChange: (Int) -> Unit = {},
    onKeyLoggingChange: (Boolean) -> Unit = {},
    onPluginErrorNotificationsChange: (Boolean) -> Unit = {},
    onCrashReportNotificationsChange: (Boolean) -> Unit = {},
) {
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
        val current = settings
        if (current == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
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
                    LogLevelRow(
                        level = current.logLevel,
                        onLevelChange = onLogLevelChange,
                    )
                    SettingsSwitchItem(
                        title = stringResource(R.string.termux_terminal_view_key_logging_enabled_title),
                        description = stringResource(
                            if (current.terminalViewKeyLogging) {
                                R.string.termux_terminal_view_key_logging_enabled_on
                            } else {
                                R.string.termux_terminal_view_key_logging_enabled_off
                            },
                        ),
                        checked = current.terminalViewKeyLogging,
                        onCheckedChange = onKeyLoggingChange,
                    )
                    SettingsSwitchItem(
                        title = stringResource(R.string.termux_plugin_error_notifications_enabled_title),
                        description = stringResource(
                            if (current.pluginErrorNotifications) {
                                R.string.termux_plugin_error_notifications_enabled_on
                            } else {
                                R.string.termux_plugin_error_notifications_enabled_off
                            },
                        ),
                        checked = current.pluginErrorNotifications,
                        onCheckedChange = onPluginErrorNotificationsChange,
                    )
                    SettingsSwitchItem(
                        title = stringResource(R.string.termux_crash_report_notifications_enabled_title),
                        description = stringResource(
                            if (current.crashReportNotifications) {
                                R.string.termux_crash_report_notifications_enabled_on
                            } else {
                                R.string.termux_crash_report_notifications_enabled_off
                            },
                        ),
                        checked = current.crashReportNotifications,
                        onCheckedChange = onCrashReportNotificationsChange,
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
                        description = stringResource(
                            if (current.softKeyboardEnabled) {
                                R.string.termux_soft_keyboard_enabled_on
                            } else {
                                R.string.termux_soft_keyboard_enabled_off
                            },
                        ),
                        checked = current.softKeyboardEnabled,
                        onCheckedChange = onSoftKeyboardChange,
                    )
                    SettingsSwitchItem(
                        title = stringResource(R.string.termux_soft_keyboard_enabled_only_if_no_hardware_title),
                        description = stringResource(
                            if (current.softKeyboardEnabledOnlyIfNoHardware) {
                                R.string.termux_soft_keyboard_enabled_only_if_no_hardware_on
                            } else {
                                R.string.termux_soft_keyboard_enabled_only_if_no_hardware_off
                            },
                        ),
                        checked = current.softKeyboardEnabledOnlyIfNoHardware,
                        onCheckedChange = onSoftKeyboardOnlyIfNoHardwareChange,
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
                        description = stringResource(
                            if (current.terminalMarginAdjustment) {
                                R.string.termux_terminal_view_terminal_margin_adjustment_on
                            } else {
                                R.string.termux_terminal_view_terminal_margin_adjustment_off
                            },
                        ),
                        checked = current.terminalMarginAdjustment,
                        onCheckedChange = onMarginAdjustmentChange,
                    )
                }
            }
        }
    }
}

/**
 * Log level, as a plain row that opens a radio list.
 *
 * Shared by this page and the plugin groups so one setting looks the same wherever it is offered. The
 * labels come from [Logger] rather than from a table of our own, because they have to match the level
 * names the user sees in logcat.
 */
@Composable
internal fun LogLevelRow(
    level: Int,
    onLevelChange: (Int) -> Unit,
    enabled: Boolean = true,
) {
    val context = LocalContext.current
    val levels = remember { Logger.getLogLevelsArray().map { it.toString().toInt() } }

    SettingsChoiceItem(
        title = stringResource(R.string.termux_log_level_title),
        selectedValue = level,
        options = levels,
        enabled = enabled,
        optionLabel = { value ->
            runCatching {
                Logger.getLogLevelLabelsArray(context, arrayOf(value.toString()), true)
                    ?.firstOrNull()
                    ?.toString()
            }.getOrNull() ?: "Level $value"
        },
        onValueChange = onLevelChange,
    )
}
