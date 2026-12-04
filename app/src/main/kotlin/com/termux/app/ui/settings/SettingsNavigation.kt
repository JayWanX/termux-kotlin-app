package com.termux.app.ui.settings

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.termux.app.activities.SettingsActivity
import com.termux.app.styling.StylingActivity
import com.termux.app.terminal.TermuxTerminalSessionActivityClient
import com.termux.app.ui.compose.theme.TermuxTheme
import com.termux.shared.activity.ActivityUtils
import dagger.hilt.android.AndroidEntryPoint

/**
 * The settings screen that owns terminal *behaviour*: font size, toolbar, bell, keys, margins, profiles.
 *
 * **Why this needed registering.** It was fully written and bound to [com.termux.app.ui.settings.data.TerminalSettingsStore],
 * but its Activity was declared in a file that no manifest referenced, so nothing could open it, and the
 * switches it owns (soft keyboard, keep screen on, toolbar, bell, back key, volume keys) had no reachable
 * UI at all. A screen that exists and cannot be opened is indistinguishable from a screen that was never
 * written, except that it keeps the bugs that were fixed in it from reaching the user.
 *
 * **Two settings screens, two subjects.** This one is the terminal. App-level things — the language
 * picker, assistant configuration, debugging toggles, about, and the command-line preference screens
 * inherited from upstream — stay in [SettingsActivity], linked from the bottom of this screen. That split
 * follows what each screen can actually change: everything here writes `termux.properties` or
 * `TermuxAppSharedPreferences`, and everything there writes something app-wide.
 */
@AndroidEntryPoint
class ComposeSettingsActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Read before the composition: which palette applies is decided by `colors.properties`, the same
        // file and the same rule `TermuxActivity` uses, so this screen and the terminal cannot disagree.
        val isDark = TermuxTerminalSessionActivityClient.preferredPaletteIsDark(this)

        setContent {
            TermuxTheme(isDarkPalette = isDark) {
                // No explicit inset padding: the window is translucent-status like the terminal's, and
                // Material3's `TopAppBar` already applies the status-bar inset through its own
                // `windowInsets`. Adding it here as well would push the bar down twice.
                Surface(color = MaterialTheme.colorScheme.background) {
                    SettingsNavigation(onNavigateBack = { finish() })
                }
            }
        }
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
                onNavigateToStyling = {
                    ActivityUtils.startActivity(context, Intent(context, StylingActivity::class.java))
                },
                onNavigateToAppSettings = {
                    ActivityUtils.startActivity(context, Intent(context, SettingsActivity::class.java))
                },
                onNavigateToProfiles = {
                    navController.navigate(SettingsDestination.Profiles.route)
                },
            )
        }

        composable(SettingsDestination.Profiles.route) {
            ProfilesScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }
    }
}

/** Settings navigation destinations. */
sealed class SettingsDestination(val route: String) {
    data object Main : SettingsDestination("settings_main")
    data object Profiles : SettingsDestination("settings_profiles")
}
