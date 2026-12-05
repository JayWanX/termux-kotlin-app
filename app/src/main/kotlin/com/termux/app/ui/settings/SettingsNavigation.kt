package com.termux.app.ui.settings

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.termux.app.activities.SettingsActivity
import com.termux.app.styling.BuiltInColorSchemes
import com.termux.app.styling.StylingManager
import com.termux.app.terminal.TerminalPalette
import com.termux.app.ui.compose.theme.TermuxTheme
import com.termux.app.ui.settings.data.TerminalSettingsStore
import com.termux.app.ui.settings.data.TermuxSettings
import com.termux.shared.activity.ActivityUtils
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * The settings screen.
 *
 * **One screen, four categories.** Appearance, Terminal, Assistant, App — see [SettingsScreen]. This used
 * to be two screens, with the second reachable only from a row inside the *About* category, which is where
 * the hierarchy stopped describing what the screen was for.
 *
 * **The palette follows the settings, instead of being read once.** The activity used to resolve
 * `preferredPaletteIsDark` in `onCreate` and pass the answer as a constant. Choosing a light palette while
 * this screen was in front therefore could not change it: nothing re-read the file, and the page kept the
 * dark one until the activity was destroyed — which is exactly the "changing the palette does not take
 * effect here" report. Now the palette is derived from the settings flow, so the page repaints on the write
 * that applies the palette.
 */
@AndroidEntryPoint
class ComposeSettingsActivity : ComponentActivity() {

    @Inject
    lateinit var settingsStore: TerminalSettingsStore

    @Inject
    lateinit var stylingManager: StylingManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // The window theme still has to be chosen before `super.onCreate` — that is when the decor is
        // built and the theme attributes are resolved — so the *initial* palette is read here. Everything
        // after this point follows the store.
        val initialIsDark = resolveIsDark(TermuxSettings.Defaults.COLOR_SCHEME)
        setTheme(
            if (initialIsDark) com.termux.R.style.Theme_TermuxApp_Settings
            else com.termux.R.style.Theme_TermuxApp_Settings_Light,
        )

        setContent {
            val settings by settingsStore.settingsFlow.collectAsState(initial = null)
            val schemeName = settings?.colorSchemeName ?: TermuxSettings.Defaults.COLOR_SCHEME
            val scheme = remember(schemeName) {
                stylingManager.getColorScheme(schemeName) ?: BuiltInColorSchemes.Default
            }
            val palette = remember(scheme) { TerminalPalette.fromBackground(scheme.background.toLong()) }

            TermuxTheme(palette = palette) {
                // The band behind the translucent status bar is the *window* background, not something the
                // composition paints — `window.statusBarColor` is ignored under
                // `windowTranslucentStatus`. Setting the window background is what actually makes that
                // strip follow the palette without rebuilding the activity.
                SyncWindowBackground(palette.surface)

                Surface(color = MaterialTheme.colorScheme.background) {
                    SettingsNavigation(onNavigateBack = { finish() })
                }
            }
        }
    }

    /** Which palette the terminal is showing, resolved from `colors.properties`. */
    private fun resolveIsDark(schemeName: String): Boolean {
        val scheme = stylingManager.getColorScheme(schemeName) ?: BuiltInColorSchemes.Default
        return TerminalPalette.fromBackground(scheme.background.toLong()).isDark
    }
}

/**
 * Keeps the window's own background in step with the palette.
 *
 * Required because every activity in this app sets `windowTranslucentStatus`, under which the framework
 * ignores `window.statusBarColor` and shows whatever is painted behind the bar. Assigning the status-bar
 * colour was the previous attempt: it looked right in code, did nothing on screen, and left a light page
 * under a dark strip.
 *
 * `LaunchedEffect` rather than `SideEffect`: the latter runs after every successful composition, and this
 * screen recomposes on every write to any setting.
 */
@Composable
private fun SyncWindowBackground(surface: Int) {
    val view = LocalView.current
    if (view.isInEditMode) return

    val colour = remember(surface) { Color(surface).toArgb() }
    LaunchedEffect(colour) {
        val window = (view.context as? android.app.Activity)?.window ?: return@LaunchedEffect
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(colour))
    }
}

/** Settings navigation graph. */
@Composable
fun SettingsNavigation(
    onNavigateBack: () -> Unit
) {
    val navController = rememberNavController()
    val context = LocalContext.current

    NavHost(
        navController = navController,
        startDestination = SettingsDestination.Main.route,
    ) {
        composable(SettingsDestination.Main.route) {
            SettingsScreen(
                onNavigateBack = onNavigateBack,
                onNavigateToLanguage = { navController.navigate(SettingsDestination.Language.route) },
                onNavigateToAppearance = { navController.navigate(SettingsDestination.Appearance.route) },
                onNavigateToTerminal = { navController.navigate(SettingsDestination.Terminal.route) },
                onNavigateToAssistant = { navController.navigate(SettingsDestination.Assistant.route) },
                onNavigateToDebugging = { navController.navigate(SettingsDestination.Debugging.route) },
                onNavigateToAbout = { navController.navigate(SettingsDestination.About.route) },
            )
        }

        composable(SettingsDestination.Language.route) {
            LanguageScreen(onNavigateBack = { navController.popBackStack() })
        }

        composable(SettingsDestination.Appearance.route) {
            AppearanceScreen(onNavigateBack = { navController.popBackStack() })
        }

        composable(SettingsDestination.Terminal.route) {
            TerminalScreen(onNavigateBack = { navController.popBackStack() })
        }

        composable(SettingsDestination.Assistant.route) {
            AssistantScreen(onNavigateBack = { navController.popBackStack() })
        }

        composable(SettingsDestination.Debugging.route) {
            DebuggingScreen(onNavigateBack = { navController.popBackStack() })
        }

        composable(SettingsDestination.About.route) {
            AboutScreen(onNavigateBack = { navController.popBackStack() })
        }
    }
}

/** Settings navigation destinations. */
sealed class SettingsDestination(val route: String) {
    data object Main : SettingsDestination("settings_main")
    data object Language : SettingsDestination("settings_language")
    data object Appearance : SettingsDestination("settings_appearance")
    data object Terminal : SettingsDestination("settings_terminal")
    data object Assistant : SettingsDestination("settings_assistant")
    data object Debugging : SettingsDestination("settings_debugging")
    data object About : SettingsDestination("settings_about")
}
