package com.termux.app.ui.settings

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.termux.app.ui.compose.theme.TermuxTheme
import dagger.hilt.android.AndroidEntryPoint

/** Compose-based Settings Activity. */
@AndroidEntryPoint
class ComposeSettingsActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            // hiltViewModel() is a composable, so it has to be read inside setContent rather than in
            // onCreate. The LocalViewModelStoreOwner set up by setContent is this activity.
            val viewModel: SettingsViewModel = hiltViewModel()
            val theme by viewModel.activeTheme.collectAsState()
            TermuxTheme(
                theme = theme
            ) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    SettingsNavigation(
                        onNavigateBack = { finish() }
                    )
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

    NavHost(
        navController = navController,
        startDestination = SettingsDestination.Main.route
    ) {
        composable(SettingsDestination.Main.route) {
            SettingsScreen(
                onNavigateBack = onNavigateBack,
                onNavigateToThemeGallery = {
                    navController.navigate(SettingsDestination.ThemeGallery.route)
                },
                onNavigateToProfiles = {
                    navController.navigate(SettingsDestination.Profiles.route)
                }
            )
        }

        composable(SettingsDestination.ThemeGallery.route) {
            ThemeGalleryScreen(
                onNavigateBack = { navController.popBackStack() }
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
    data object ThemeGallery : SettingsDestination("settings_theme_gallery")
    data object Profiles : SettingsDestination("settings_profiles")
}

/**
 * Termux Settings Material 3 theme.
 *
 * Delegates to the shared [TermuxTheme] so settings screens use exactly the same
 * palette as the styling screen and the XML themed activities.
 */
@Composable
fun TermuxSettingsTheme(
    theme: com.termux.app.ui.settings.data.Theme?,
    content: @Composable () -> Unit
) {
    TermuxTheme(theme = theme) {
        content()
    }
}
