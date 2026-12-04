package com.termux.app.ui.settings

import androidx.compose.animation.*
import androidx.compose.animation.core.*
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.termux.R
import com.termux.app.styling.ColorScheme
import com.termux.app.styling.TerminalFonts
import com.termux.app.ui.settings.components.*
import com.termux.app.ui.settings.data.*

/**
 * The one settings screen.
 *
 * **Four top-level categories, no nesting.** Appearance, Terminal, Assistant, App. The previous layout had
 * a "Terminal Styling" row that opened a second full screen, and an "App settings" row inside the *About*
 * category that opened a third — so the things a user changes most often were three taps deep, and the
 * screen's own hierarchy said that "about this app" was a more important grouping than "configure the
 * assistant". Neither was true.
 *
 * **Palette and font are inline.** They were the standalone styling screen, and keeping them there had a
 * concrete cost: the two screens each owned a font-size slider, and they had different ranges (8–32 here,
 * 6–42 there) and different step counts. One setting, two answers — the same shape of bug that made the
 * palette picker's checkmark disagree with the terminal. A control that appears once cannot disagree with
 * itself.
 *
 * **Colours follow the store, not a value read at creation.** The screen used to read the palette once in
 * `onCreate` and treat it as a constant, so choosing a light palette while this screen was in front left it
 * on the old one until the activity was destroyed. It now derives the palette from the settings flow, so
 * the page repaints as the palette changes. See [com.termux.app.ui.settings.SettingsNavigation].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit,
    onNavigateToAppSettings: () -> Unit = {},
    onNavigateToProfiles: () -> Unit = {},
    onPaletteFamilyChanged: () -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val isSearchActive by viewModel.isSearchActive.collectAsState()
    val activeProfile by viewModel.activeProfile.collectAsState()
    val schemes by viewModel.schemes.collectAsState()
    val fonts by viewModel.fonts.collectAsState()

    Scaffold(
        topBar = {
            SettingsTopBar(
                isSearchActive = isSearchActive,
                searchQuery = searchQuery,
                onSearchQueryChange = viewModel::updateSearchQuery,
                onSearchActiveChange = viewModel::setSearchActive,
                onNavigateBack = onNavigateBack
            )
        }
    ) { paddingValues ->
        when (val state = uiState) {
            is SettingsUiState.Loading -> {
                LoadingContent(paddingValues)
            }
            is SettingsUiState.Ready -> {
                SettingsContent(
                    settings = state.settings,
                    activeProfile = activeProfile,
                    schemes = schemes,
                    fonts = fonts,
                    typefaceOf = viewModel::typefaceOf,
                    searchQuery = searchQuery,
                    viewModel = viewModel,
                    onNavigateToAppSettings = onNavigateToAppSettings,
                    onNavigateToProfiles = onNavigateToProfiles,
                    onPaletteFamilyChanged = onPaletteFamilyChanged,
                    modifier = Modifier.padding(paddingValues)
                )
            }
            is SettingsUiState.Error -> {
                ErrorContent(state.message, paddingValues)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsTopBar(
    isSearchActive: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onSearchActiveChange: (Boolean) -> Unit,
    onNavigateBack: () -> Unit
) {
    if (isSearchActive) {
        SearchBar(
            query = searchQuery,
            onQueryChange = onSearchQueryChange,
            onSearch = {},
            active = true,
            onActiveChange = { if (!it) onSearchActiveChange(false) },
            placeholder = { Text(stringResource(R.string.settings_search_hint)) },
            leadingIcon = {
                IconButton(onClick = { onSearchActiveChange(false) }) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        stringResource(R.string.settings_close_search)
                    )
                }
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchQueryChange("") }) {
                        Icon(Icons.Default.Clear, stringResource(R.string.settings_clear_search))
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            // Search suggestions could go here
        }
    } else {
        TopAppBar(
            title = { Text(stringResource(R.string.settings_title)) },
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.settings_back))
                }
            },
            actions = {
                IconButton(onClick = { onSearchActiveChange(true) }) {
                    Icon(Icons.Default.Search, stringResource(R.string.settings_search))
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface,
                titleContentColor = MaterialTheme.colorScheme.onSurface,
                navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                actionIconContentColor = MaterialTheme.colorScheme.onSurface,
            )
        )
    }
}

@Composable
private fun SettingsContent(
    settings: TermuxSettings,
    activeProfile: Profile?,
    schemes: List<ColorScheme>,
    fonts: List<TerminalFonts.Entry>,
    typefaceOf: (String) -> android.graphics.Typeface?,
    searchQuery: String,
    viewModel: SettingsViewModel,
    onNavigateToAppSettings: () -> Unit,
    onNavigateToProfiles: () -> Unit,
    onPaletteFamilyChanged: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 8.dp)
    ) {
        item {
            ActiveProfileCard(
                profile = activeProfile,
                onClick = onNavigateToProfiles,
                isVisible = searchQuery.isEmpty() ||
                    "profile".contains(searchQuery, ignoreCase = true)
            )
        }

        item {
            AppearanceSection(
                settings = settings,
                schemes = schemes,
                fonts = fonts,
                typefaceOf = typefaceOf,
                searchQuery = searchQuery,
                onSchemeSelected = { scheme ->
                    viewModel.updateColorScheme(scheme)
                    // A palette that flips dark/light has to rebuild the window: the activity theme is
                    // chosen before `onCreate` returns, and the band behind the translucent status bar is
                    // the *window* background, not something the composition paints.
                    if (scheme.isDifferentFamily(settings.colorSchemeName, schemes)) {
                        onPaletteFamilyChanged()
                    }
                },
                viewModel = viewModel,
            )
        }

        item {
            TerminalSection(
                settings = settings,
                searchQuery = searchQuery,
                onSoftKeyboardChange = viewModel::updateSoftKeyboard,
                onKeepScreenOnChange = viewModel::updateKeepScreenOn,
                onToolbarVisibleChange = viewModel::updateToolbarVisible,
                onBellChange = viewModel::updateBell,
                onVibrationChange = viewModel::updateVibration,
                onBackKeyBehaviorChange = viewModel::updateBackKeyBehavior,
                onVolumeKeysBehaviorChange = viewModel::updateVolumeKeysBehavior,
            )
        }

        item {
            // Loaded by class name, not imported. The layering rule is that deleting
            // `com.termux.app.ai` leaves a working app; an import here would make the settings screen
            // depend on the assistant and the rule would be false. When the package is absent the lookup
            // fails and the category simply is not built — which is exactly the behaviour required.
            //
            // Resolved once per screen rather than per recomposition: this reflects, so doing it on every
            // frame of a slider drag would be a discouraged reflective load per pixel.
            val assistantSection = remember {
                OptionalSettingsSections.load(OptionalSettingsSections.ASSISTANT, context)
            }
            assistantSection?.Content(searchQuery)
        }

        item {
            AppSection(
                searchQuery = searchQuery,
                onResetToDefaults = viewModel::resetToDefaults,
                onOpenAppSettings = onNavigateToAppSettings
            )
        }
    }
}

/**
 * Whether moving to [this] scheme changes the light/dark family, and so requires a window rebuild.
 *
 * The terminal is rebuilt only when the family changes. The UI has exactly two palettes and the terminal
 * has a dozen; two dark schemes produce byte-identical chrome, so rebuilding for them would flash the
 * screen to show the same colours.
 */
private fun ColorScheme.isDifferentFamily(
    currentName: String?,
    all: List<ColorScheme>,
): Boolean {
    val current = all.firstOrNull { it.name == currentName } ?: return false
    val wasDark = com.termux.shared.theme.TermuxUiColorScheme.isDarkBackground(current.background)
    val isDark = com.termux.shared.theme.TermuxUiColorScheme.isDarkBackground(background)
    return wasDark != isDark
}

@Composable
private fun ActiveProfileCard(
    profile: Profile?,
    onClick: () -> Unit,
    isVisible: Boolean
) {
    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically()
    ) {
        Card(
            onClick = onClick,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_active_profile),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                    )
                    Text(
                        text = profile?.name ?: stringResource(R.string.settings_default),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    profile?.description?.let { desc ->
                        Text(
                            text = desc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    Icons.Default.ChevronRight,
                    contentDescription = stringResource(R.string.settings_view_profiles),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}

@Composable
private fun LoadingContent(paddingValues: PaddingValues) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(paddingValues),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator()
    }
}

@Composable
private fun ErrorContent(message: String, paddingValues: PaddingValues) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(paddingValues),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                Icons.Default.Error,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(48.dp)
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}
