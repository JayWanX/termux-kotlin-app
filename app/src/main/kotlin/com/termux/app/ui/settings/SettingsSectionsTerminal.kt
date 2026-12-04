package com.termux.app.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.termux.R
import com.termux.app.ui.settings.components.*
import com.termux.app.ui.settings.data.*

/**
 * Terminal behaviour: the switches that change how the terminal itself responds.
 *
 * The bell and vibration rows are two switches over one property (`bell-character` is a single value), so
 * the two setters are sent together — writing either alone would clobber the other from a stale snapshot.
 */
@Composable
internal fun TerminalSection(
    settings: TermuxSettings,
    searchQuery: String,
    onSoftKeyboardChange: (Boolean) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    onToolbarVisibleChange: (Boolean) -> Unit,
    onBellChange: (Boolean) -> Unit,
    onVibrationChange: (Boolean) -> Unit,
    onBackKeyBehaviorChange: (BackKeyBehavior) -> Unit,
    onVolumeKeysBehaviorChange: (VolumeKeysBehavior) -> Unit,
) {
    val isVisible = searchQuery.isEmpty() ||
        listOf(
            stringResource(R.string.settings_category_terminal),
            stringResource(R.string.settings_soft_keyboard),
            stringResource(R.string.settings_keep_screen_on),
            stringResource(R.string.settings_show_toolbar),
            stringResource(R.string.settings_terminal_bell),
            stringResource(R.string.settings_vibration),
            "terminal", "behavior", "keyboard", "screen", "toolbar",
            "bell", "vibration", "back", "volume", "key",
        ).any { it.contains(searchQuery, ignoreCase = true) }

    SettingsCategory(
        title = stringResource(R.string.settings_category_terminal),
        icon = Icons.Default.Terminal,
        isVisible = isVisible,
    ) {
        SettingsSwitchItem(
            title = stringResource(R.string.settings_show_toolbar),
            description = stringResource(R.string.settings_show_toolbar_description),
            checked = settings.toolbarVisible,
            onCheckedChange = onToolbarVisibleChange,
        )

        SettingsSwitchItem(
            title = stringResource(R.string.settings_soft_keyboard),
            description = stringResource(R.string.settings_soft_keyboard_description),
            checked = settings.softKeyboardEnabled,
            onCheckedChange = onSoftKeyboardChange,
        )

        SettingsSwitchItem(
            title = stringResource(R.string.settings_keep_screen_on),
            description = stringResource(R.string.settings_keep_screen_on_description),
            checked = settings.keepScreenOn,
            onCheckedChange = onKeepScreenOnChange,
        )

        SettingsDivider()

        SettingsSwitchItem(
            title = stringResource(R.string.settings_terminal_bell),
            description = stringResource(R.string.settings_terminal_bell_description),
            checked = settings.bellEnabled,
            onCheckedChange = onBellChange,
        )

        SettingsSwitchItem(
            title = stringResource(R.string.settings_vibration),
            description = stringResource(R.string.settings_vibration_description),
            checked = settings.vibrateOnBell,
            onCheckedChange = onVibrationChange,
        )

        SettingsDivider()

        SettingsDropdownItem(
            title = stringResource(R.string.settings_back_key_behavior),
            description = stringResource(R.string.settings_back_key_behavior_description),
            selectedValue = settings.backKeyBehavior,
            options = BackKeyBehavior.entries.toList(),
            onValueChange = onBackKeyBehaviorChange,
            optionLabel = {
                stringResource(
                    when (it) {
                        BackKeyBehavior.BACK -> R.string.settings_back_key_navigate
                        BackKeyBehavior.ESCAPE -> R.string.settings_back_key_escape
                    }
                )
            },
        )

        SettingsDropdownItem(
            title = stringResource(R.string.settings_volume_keys_behavior),
            description = stringResource(R.string.settings_volume_keys_behavior_description),
            selectedValue = settings.volumeKeysBehavior,
            options = VolumeKeysBehavior.entries.toList(),
            onValueChange = onVolumeKeysBehaviorChange,
            optionLabel = {
                stringResource(
                    when (it) {
                        VolumeKeysBehavior.VOLUME -> R.string.settings_volume_adjust
                        VolumeKeysBehavior.FONT_SIZE -> R.string.settings_volume_font_size
                    }
                )
            },
        )
    }
}

/**
 * The app-level category: everything that is not about the terminal.
 *
 * This is what used to be a row inside About that opened a second, separate settings screen. Keeping the
 * two screens meant the app had two settings entry points and a hierarchy that told the user "about" was
 * a grouping of settings. What is genuinely app-level — language, debugging, about, the inherited
 * upstream preference screens — is reached from here instead.
 */
@Composable
internal fun AppSection(
    searchQuery: String,
    onResetToDefaults: () -> Unit,
    onOpenAppSettings: () -> Unit,
) {
    var showResetDialog by remember { mutableStateOf(false) }

    val isVisible = searchQuery.isEmpty() ||
        listOf(
            stringResource(R.string.settings_category_app),
            stringResource(R.string.settings_version),
            stringResource(R.string.settings_open_app_settings),
            "app", "about", "reset", "default", "version", "language", "debug",
        ).any { it.contains(searchQuery, ignoreCase = true) }

    SettingsCategory(
        title = stringResource(R.string.settings_category_app),
        icon = Icons.Default.Info,
        isVisible = isVisible,
    ) {
        SettingsClickableItem(
            title = stringResource(R.string.settings_open_app_settings),
            description = stringResource(R.string.settings_open_app_settings_description),
            onClick = onOpenAppSettings,
            icon = Icons.Default.Settings,
        )

        SettingsDivider()

        SettingsClickableItem(
            title = stringResource(R.string.settings_version),
            value = "1.0.0", // TODO: Read from BuildConfig once the version is exposed there.
            onClick = {},
        )

        SettingsDivider()

        SettingsClickableItem(
            title = stringResource(R.string.settings_reset_to_defaults),
            description = stringResource(R.string.settings_reset_to_defaults_description),
            onClick = { showResetDialog = true },
            icon = Icons.Default.RestartAlt,
        )
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text(stringResource(R.string.settings_reset_title)) },
            text = { Text(stringResource(R.string.settings_reset_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onResetToDefaults()
                        showResetDialog = false
                    }
                ) {
                    Text(
                        stringResource(R.string.action_reset),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text(stringResource(R.string.action_cancel_generic))
                }
            }
        )
    }
}
