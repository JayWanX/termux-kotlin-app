package com.termux.app.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.termux.R
import com.termux.app.ui.settings.components.SettingsDivider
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
