package com.termux.app.ui.settings

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.termux.R
import com.termux.app.locale.AppLocaleManager
import com.termux.app.ui.settings.components.SettingsClickableItem
import com.termux.app.ui.settings.components.SettingsDivider

/**
 * The main settings screen: a list of topics, one row each.
 *
 * This is the 606ffde shape. The rewrite had turned the page into a stack of cards holding switches —
 * and turned Language into a page of its own that could not actually apply the choice.
 *
 * Seven rows, in this order: Language (inline dropdown), Appearance, Terminal, Assistant, Termux,
 * Plugins, About. Each of the six below Language opens a page, and **those pages lay their contents out
 * flat** — nothing there is folded behind a chevron.
 *
 * Termux is not a plugin. It is this app's own preference screens, which 606ffde grouped under a
 * "Termux" entry of its own; the plugins are the separate Termux:API/Float/Tasker/Widget apps, and they
 * live under the Plugins entry.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit,
    onNavigateToAppearance: () -> Unit = {},
    onNavigateToTerminal: () -> Unit = {},
    onNavigateToAssistant: () -> Unit = {},
    onNavigateToTermux: () -> Unit = {},
    onNavigateToPlugins: () -> Unit = {},
    onNavigateToAbout: () -> Unit = {},
) {
    val viewModel: SettingsViewModel = hiltViewModel()
    val settings by viewModel.settings.collectAsState()

    SettingsScreenContent(
        onNavigateBack = onNavigateBack,
        onNavigateToAppearance = onNavigateToAppearance,
        onNavigateToTerminal = onNavigateToTerminal,
        onNavigateToAssistant = onNavigateToAssistant,
        onNavigateToTermux = onNavigateToTermux,
        onNavigateToPlugins = onNavigateToPlugins,
        onNavigateToAbout = onNavigateToAbout,
        toolbarVisible = settings?.toolbarVisible,
    )
}

/**
 * The screen's body, without the ViewModel.
 *
 * Split out so it can be composed with a fixed snapshot in a test: the row list and its margin are the
 * subject, and they need no injected store to be drawn.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreenContent(
    onNavigateBack: () -> Unit,
    onNavigateToAppearance: () -> Unit = {},
    onNavigateToTerminal: () -> Unit = {},
    onNavigateToAssistant: () -> Unit = {},
    onNavigateToTermux: () -> Unit = {},
    onNavigateToPlugins: () -> Unit = {},
    onNavigateToAbout: () -> Unit = {},
    /** Only used to label the language row; null while the first read is still in flight. */
    toolbarVisible: Boolean? = null,
) {
    val context = LocalContext.current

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
            // The rewrite's list had vertical-only padding, so every row sat flush against the left
            // edge. 20 dp keeps a clear gutter without wasting width on a phone.
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        ) {
            item { LanguageRow(context = context) }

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
                    title = stringResource(R.string.termux_preferences_title),
                    description = stringResource(R.string.termux_preferences_summary),
                    onClick = onNavigateToTermux,
                    icon = Icons.Default.Apps,
                )
            }

            item { SettingsDivider() }
            item {
                SettingsClickableItem(
                    title = stringResource(R.string.settings_category_plugins),
                    description = stringResource(R.string.settings_category_plugins_description),
                    onClick = onNavigateToPlugins,
                    icon = Icons.Default.Extension,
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

/**
 * The language row, inline on the main page.
 *
 * 606ffde kept its ListPreference here for the same reason: it changes how every other row is labelled,
 * so a user who cannot read the current language must not have to navigate to find it.
 */
@Composable
private fun LanguageRow(context: android.content.Context) {
    var selected by remember { mutableStateOf(AppLocaleManager.getSelectedTag(context)) }
    val entries = context.resources.getStringArray(R.array.app_language_entries)
    val values = context.resources.getStringArray(R.array.app_language_values)

    // `LocalContext` inside a Compose hierarchy is a ContextWrapper, not the Activity, so
    // `context as? Activity` silently failed and the screen never rebuilt — which is why picking a
    // language looked applied and changed nothing. `LocalView` carries the real hosted view, and its
    // context is the Activity.
    val activity = LocalView.current.context as? android.app.Activity

    // A dialog, not an inline dropdown field. 606ffde's ListPreference was a plain row whose summary
    // was the current choice and whose dialog listed the options; an embedded text field made this the
    // one row on the page with a box around it, which is the "seam" it looked like.
    var picking by remember { mutableStateOf(false) }

    val labels = values.mapIndexed { index, tag -> entries.getOrNull(index) ?: tag }

    SettingsClickableItem(
        title = stringResource(R.string.settings_category_language),
        description = stringResource(R.string.settings_category_language_description),
        value = entries.getOrNull(values.indexOf(selected)) ?: selected,
        onClick = { picking = true },
        // Every other row on this page carries an icon; a row without one breaks the column the eye
        // follows down the list.
        icon = Icons.Default.Translate,
    )

    if (picking) {
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text(stringResource(R.string.settings_language_title)) },
            text = {
                Column {
                    values.forEachIndexed { index, tag ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    picking = false
                                    selected = tag
                                    AppLocaleManager.setSelectedTag(activity ?: context, tag)
                                    // Deferred a turn: the dialog is still dismissing itself, and
                                    // recreating underneath that teardown tears the window down
                                    // mid-dismissal. recreate() is what shows the change — the Activity
                                    // resolved its resources in attachBaseContext.
                                    Handler(Looper.getMainLooper()).post { activity?.recreate() }
                                }
                                .padding(vertical = 12.dp, horizontal = 8.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = tag == selected, onClick = null)
                            Spacer(Modifier.width(12.dp))
                            Text(labels[index], style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { picking = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
}
