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
import com.termux.app.ui.settings.components.SettingsClickableItem
import com.termux.app.ui.settings.components.SettingsDivider
import com.termux.app.ui.settings.data.TermuxSettings

/**
 * The main settings screen.
 *
 * **One top-level page with six entries.** Language, Appearance, Terminal, Assistant, Debugging,
 * About. Each entry opens a focused screen; nothing is stacked here except the six rows.
 *
 * This used to be four collapsible categories with every switch dumped on one scroll, and before
 * that a row inside "About" opened a second full settings screen. Both were the same mistake: a
 * settings screen is a list of *topics*, not a list of switches.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit,
    onNavigateToLanguage: () -> Unit = {},
    onNavigateToAppearance: () -> Unit = {},
    onNavigateToTerminal: () -> Unit = {},
    onNavigateToAssistant: () -> Unit = {},
    onNavigateToDebugging: () -> Unit = {},
    onNavigateToAbout: () -> Unit = {},
) {
    val settings by viewModel.settings.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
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
            contentPadding = PaddingValues(vertical = 8.dp),
        ) {
            item {
                SettingsClickableItem(
                    title = stringResource(R.string.settings_category_language),
                    description = stringResource(R.string.settings_category_language_description),
                    onClick = onNavigateToLanguage,
                    icon = Icons.Default.TextFields,
                )
            }
            item { SettingsDivider() }
            item {
                SettingsClickableItem(
                    title = stringResource(R.string.settings_category_appearance),
                    description = stringResource(R.string.settings_category_appearance_description),
                    onClick = onNavigateToAppearance,
                    icon = Icons.Default.Palette,
                )
            }
            item { SettingsDivider() }
            item {
                SettingsClickableItem(
                    title = stringResource(R.string.settings_category_terminal),
                    description = stringResource(R.string.settings_category_terminal_description),
                    onClick = onNavigateToTerminal,
                    icon = Icons.Default.Terminal,
                )
            }
            item { SettingsDivider() }
            item {
                SettingsClickableItem(
                    title = stringResource(R.string.assistant_preferences_title),
                    description = stringResource(R.string.settings_category_assistant_description),
                    onClick = onNavigateToAssistant,
                    icon = Icons.Default.SmartToy,
                )
            }
            item { SettingsDivider() }
            item {
                SettingsClickableItem(
                    title = stringResource(R.string.termux_debugging_preferences_title),
                    description = stringResource(R.string.settings_category_debugging_description),
                    onClick = onNavigateToDebugging,
                    icon = Icons.Default.BugReport,
                )
            }
            item { SettingsDivider() }
            item {
                SettingsClickableItem(
                    title = stringResource(R.string.about_preference_title),
                    description = stringResource(R.string.settings_category_about_description),
                    onClick = onNavigateToAbout,
                    icon = Icons.Default.Info,
                )
            }
        }
    }
}