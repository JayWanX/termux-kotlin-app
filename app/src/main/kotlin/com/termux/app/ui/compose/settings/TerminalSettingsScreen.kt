package com.termux.app.ui.compose.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.termux.R
import com.termux.app.ui.viewmodel.TerminalSettingsViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TerminalSettingsScreen(
    onNavigateBack: () -> Unit,
    viewModel: TerminalSettingsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.terminal_settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            // Font Settings Section
            SettingsSection(
                title = stringResource(R.string.terminal_settings_font),
                icon = Icons.Default.TextFields
            ) {
                // Font Size
                SettingsSlider(
                    title = stringResource(R.string.settings_font_size),
                    value = uiState.fontSize.toFloat(),
                    valueRange = 6f..32f,
                    steps = 25,
                    valueLabel = "${uiState.fontSize}sp",
                    onValueChange = { viewModel.setFontSize(it.toInt()) }
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Keyboard Settings Section
            SettingsSection(
                title = stringResource(R.string.terminal_settings_keyboard),
                icon = Icons.Default.Keyboard
            ) {
                SettingsSwitch(
                    title = stringResource(R.string.terminal_settings_extra_keys),
                    subtitle = stringResource(R.string.terminal_settings_extra_keys_subtitle),
                    checked = uiState.extraKeysEnabled,
                    onCheckedChange = viewModel::setExtraKeysEnabled
                )

                SettingsSwitch(
                    title = stringResource(R.string.terminal_settings_vibrate_key),
                    subtitle = stringResource(R.string.terminal_settings_vibrate_key_subtitle),
                    checked = uiState.vibrateOnKey,
                    onCheckedChange = viewModel::setVibrateOnKey
                )

                SettingsSwitch(
                    title = stringResource(R.string.settings_soft_keyboard),
                    subtitle = stringResource(R.string.terminal_settings_soft_keyboard_subtitle),
                    checked = uiState.softKeyboardEnabled,
                    onCheckedChange = viewModel::setSoftKeyboardEnabled
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Appearance Settings Section
            SettingsSection(
                title = stringResource(R.string.terminal_settings_appearance),
                icon = Icons.Default.Palette
            ) {
                SettingsSwitch(
                    title = stringResource(R.string.terminal_settings_cursor_blink),
                    subtitle = stringResource(R.string.terminal_settings_cursor_blink_subtitle),
                    checked = uiState.cursorBlink,
                    onCheckedChange = viewModel::setCursorBlink
                )

                SettingsSwitch(
                    title = stringResource(R.string.terminal_settings_bell),
                    subtitle = stringResource(R.string.terminal_settings_bell_subtitle),
                    checked = uiState.bellEnabled,
                    onCheckedChange = viewModel::setBellEnabled
                )

                SettingsSwitch(
                    title = stringResource(R.string.terminal_settings_keep_screen_on),
                    subtitle = stringResource(R.string.terminal_settings_keep_screen_on_subtitle),
                    checked = uiState.keepScreenOn,
                    onCheckedChange = viewModel::setKeepScreenOn
                )
            }
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            content()
        }
    }
}

@Composable
private fun SettingsSwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun SettingsSlider(
    title: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    valueLabel: String,
    onValueChange: (Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps
        )
    }
}
