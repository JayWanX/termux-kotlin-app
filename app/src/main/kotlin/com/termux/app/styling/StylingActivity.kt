package com.termux.app.styling

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import com.termux.R
import com.termux.app.locale.AppLocaleManager
import com.termux.app.terminal.TerminalPalette
import com.termux.app.terminal.TermuxTerminalSessionActivityClient
import com.termux.app.ui.compose.theme.TermuxTheme
import com.termux.app.ui.settings.data.TerminalSettingsStore
import com.termux.app.ui.settings.data.TermuxSettings
import com.termux.shared.logger.Logger
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Terminal styling: colour scheme, font, cursor and bell.
 *
 * **What changed and why.** This screen used to own a second copy of every setting, in its own DataStore,
 * written by `StylingManager`. The terminal reads `colors.properties`, `termux.properties`,
 * `~/.termux/font.ttf` and `TermuxAppSharedPreferences` — none of which that manager wrote to — so the
 * screen showed a checkmark next to a palette the terminal had never heard of, and `StylingManager.initialize`
 * (the one function that loaded the saved scheme back) was never called by anything at all. It now reads
 * and writes [TerminalSettingsStore], which is the same store the settings screen uses and which writes
 * where the terminal reads.
 */
@AndroidEntryPoint
class StylingActivity : ComponentActivity() {

    /** Applies the language chosen inside the app before any resource is inflated. */
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(AppLocaleManager.wrap(newBase))
    }

    companion object {
        private const val LOG_TAG = "StylingActivity"
    }

    @Inject
    lateinit var settingsStore: TerminalSettingsStore

    @Inject
    lateinit var stylingManager: StylingManager

    override fun onCreate(savedInstanceState: Bundle?) {
        // Chosen before `super.onCreate`, like the settings screen does: this window is translucent-status,
        // so the colour behind the status bar is the window background, and a theme picked afterwards would
        // never reach it. Without this the screen was a light page under a dark status bar the moment a
        // light palette was selected — the status was painted from `surface_dark` while the Compose content
        // was painted from the light palette, and `window.statusBarColor` is ignored under a translucent
        // bar, so the code that tried to set it did nothing.
        setTheme(
            if (TermuxTerminalSessionActivityClient.preferredPaletteIsDark(this)) {
                R.style.Theme_TermuxApp_Settings
            } else {
                R.style.Theme_TermuxApp_Settings_Light
            },
        )
        super.onCreate(savedInstanceState)

        Logger.logInfo(LOG_TAG, "StylingActivity opened")

        setContent {
            // Read from the store, so the page cannot show a palette or a font different from the one the
            // terminal is rendering. The activity is recreated when the light/dark family changes, which is
            // why this can be a plain read rather than something that has to survive a flip.
            val settings by settingsStore.settingsFlow.collectAsState(initial = null)
            val scheme = remember(settings?.colorSchemeName) {
                stylingManager.getColorScheme(settings?.colorSchemeName ?: TermuxSettings.Defaults.COLOR_SCHEME)
                    ?: BuiltInColorSchemes.Default
            }
            val palette = remember(scheme) {
                TerminalPalette.fromBackground(scheme.background.toLong())
            }

            TermuxTheme(palette = palette) {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    StylingScreen(
                        settingsStore = settingsStore,
                        stylingManager = stylingManager,
                        settings = settings,
                        paletteIsDark = palette.isDark,
                        onClose = { finish() },
                        onPaletteFamilyChanged = { recreate() },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StylingScreen(
    settingsStore: TerminalSettingsStore,
    stylingManager: StylingManager,
    settings: TermuxSettings?,
    paletteIsDark: Boolean,
    onClose: () -> Unit,
    onPaletteFamilyChanged: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    // Read once per screen, not per recomposition: both catalogues go to disk (a directory listing for the
    // fonts, a directory listing plus a JSON parse for the user's own palettes), and every write to any
    // setting recomposes this screen.
    val fonts = remember { stylingManager.getAvailableFonts() }
    val schemes = remember { stylingManager.getAvailableSchemes() }
    val typefaces = remember(fonts) { fonts.associate { it.name to stylingManager.typefaceOf(it.name) } }

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.styling_title)) },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back))
                    }
                },
                // Explicit, not the defaults. The default title colour is `onSurface`, which is correct only
                // when the bar's container is also the surface; without pairing them the title could be drawn
                // in one role over a container of another and disappear.
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        },
    ) { paddingValues ->
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
        ) {
            StylingTabs(
                selectedTab = selectedTab,
                onTabSelected = { selectedTab = it },
                settings = settings,
                schemes = schemes,
                fonts = fonts,
                typefaceOf = { typefaces[it] },
                onSchemeSelected = { picked ->
                    scope.launch {
                        settingsStore.setColorScheme(picked.name, picked.toColorsProperties())
                        // A palette that flips light/dark has to rebuild this screen: the window theme and
                        // the colour behind the (translucent) status bar are decided before
                        // `super.onCreate` and cannot be changed afterwards.
                        if (TerminalPalette.fromBackground(picked.background.toLong()).isDark != paletteIsDark) {
                            onPaletteFamilyChanged()
                        }
                    }
                },
                onFontSelected = { name -> scope.launch { settingsStore.setFont(name) } },
                onFontSizeChanged = { size -> scope.launch { settingsStore.setFontSize(size) } },
                onCursorBlinkChanged = { enabled -> scope.launch { settingsStore.setCursorBlink(enabled) } },
                onCursorStyleChanged = { style -> scope.launch { settingsStore.setCursorStyle(style) } },
                onBellChanged = { enabled, vibrate ->
                    scope.launch { settingsStore.setBell(enabled, vibrate) }
                },
            )
        }
    }
}
