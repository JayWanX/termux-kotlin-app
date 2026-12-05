package com.termux.app.ui.settings

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.termux.app.locale.AppLocaleManager
import com.termux.app.styling.BuiltInColorSchemes
import com.termux.app.styling.StylingManager
import com.termux.app.terminal.TerminalPalette
import com.termux.app.ui.compose.theme.TermuxTheme
import com.termux.app.ui.settings.data.TerminalSettingsStore
import com.termux.app.ui.settings.data.TermuxSettings
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * The settings screen.
 *
 * Back to the 606ffde information architecture: a flat main page of cards (language, terminal,
 * appearance, assistant, Termux app, plugins, about), each opening a page whose controls are laid out
 * flat rather than behind chevrons.
 *
 * [AppearanceScreen] wears the 606ffde styling UI (Cards, the ANSI preview, per-font glyph samples), but
 * it is a page in this graph rather than a second Activity: one settings surface is what keeps a setting
 * from having two different answers. About builds its report and opens `ReportActivity`, as 606ffde did.
 *
 * The palette follows the settings, so choosing a light palette repaints this screen immediately.
 */
@AndroidEntryPoint
class ComposeSettingsActivity : ComponentActivity() {

    @Inject
    lateinit var settingsStore: TerminalSettingsStore

    @Inject
    lateinit var stylingManager: StylingManager

    /**
     * Applies the chosen language before any resource is resolved.
     *
     * This override was missing after the rewrite, and it is the whole reason "changing the language
     * does not take effect" was true even once the picker recreated the Activity: `AppLocaleManager`
     * only affects an Activity through this hook, so the recreated instance came back in the same old
     * language. The 606ffde `SettingsActivity` had it; this one did not.
     */
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(AppLocaleManager.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // The window theme has to be chosen before super.onCreate, when the decor is built and theme
        // attributes are resolved. Only the initial palette is read here; after this the store drives it.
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
                // The band behind the translucent status bar is the window background. Assigning
                // statusBarColor is ignored under windowTranslucentStatus.
                SyncWindowBackground(palette.surface)

                Surface(color = MaterialTheme.colorScheme.background) {
                    SettingsNavigation(onNavigateBack = { finish() })
                }
            }
        }
    }

    private fun resolveIsDark(schemeName: String): Boolean {
        val scheme = stylingManager.getColorScheme(schemeName) ?: BuiltInColorSchemes.Default
        return TerminalPalette.fromBackground(scheme.background.toLong()).isDark
    }
}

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

/** Settings navigation graph: one main page and the two genuinely separate topics. */
@Composable
fun SettingsNavigation(
    onNavigateBack: () -> Unit,
) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = SettingsDestination.Main.route,
    ) {
        composable(SettingsDestination.Main.route) {
            SettingsScreen(
                onNavigateBack = onNavigateBack,
                onNavigateToAppearance = { navController.navigate(SettingsDestination.Appearance.route) },
                onNavigateToTerminal = { navController.navigate(SettingsDestination.Terminal.route) },
                onNavigateToAssistant = { navController.navigate(SettingsDestination.Assistant.route) },
                onNavigateToTermux = { navController.navigate(SettingsDestination.Termux.route) },
                onNavigateToPlugins = { navController.navigate(SettingsDestination.Plugins.route) },
                onNavigateToAbout = { navController.navigate(SettingsDestination.About.route) },
            )
        }

        composable(SettingsDestination.Appearance.route) {
            AppearanceScreen(onNavigateBack = { navController.popBackStack() })
        }

        composable(SettingsDestination.Terminal.route) {
            TerminalScreen(onNavigateBack = { navController.popBackStack() })
        }

        composable(SettingsDestination.Termux.route) {
            TermuxScreen(onNavigateBack = { navController.popBackStack() })
        }

        composable(SettingsDestination.Plugins.route) {
            PluginsScreen(onNavigateBack = { navController.popBackStack() })
        }

        composable(SettingsDestination.Assistant.route) {
            AssistantScreen(onNavigateBack = { navController.popBackStack() })
        }

        composable(SettingsDestination.About.route) {
            AboutScreen(onNavigateBack = { navController.popBackStack() })
        }
    }
}

/** Settings navigation destinations. */
sealed class SettingsDestination(val route: String) {
    data object Main : SettingsDestination("settings_main")
    data object Appearance : SettingsDestination("settings_appearance")
    data object Terminal : SettingsDestination("settings_terminal")
    data object Termux : SettingsDestination("settings_termux")
    data object Plugins : SettingsDestination("settings_plugins")
    data object Assistant : SettingsDestination("settings_assistant")
    data object About : SettingsDestination("settings_about")
}
