package com.termux.app.ui.compose.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.termux.app.ui.settings.data.Theme as AppTheme
import com.termux.shared.theme.TermuxUiColorScheme

/**
 * Compose theme driven by the selected terminal theme rather than the system light/dark mode.
 *
 * All colours (surface, primary, outline, …) are derived from the active [AppTheme],
 * so the whole interface shifts with the terminal's colours instead of following Android's
 * night-mode toggle.
 */
@Composable
fun TermuxTheme(
    theme: AppTheme?,
    content: @Composable () -> Unit
) {
    val terminalTheme = theme ?: run {
        // Fallback to the built-in Dark Steel theme when no theme is resolved yet.
        AppTheme.DARK_STEEL
    }

    val scheme = TermuxUiColorScheme.from(
        TermuxUiColorScheme.TerminalTheme(
            id = terminalTheme.id,
            name = terminalTheme.name,
            background = terminalTheme.background,
            foreground = terminalTheme.foreground,
            color0 = terminalTheme.color0,
            color1 = terminalTheme.color1,
            color2 = terminalTheme.color2,
            color3 = terminalTheme.color3,
            color4 = terminalTheme.color4,
            color5 = terminalTheme.color5,
            color6 = terminalTheme.color6,
            color7 = terminalTheme.color7,
            color8 = terminalTheme.color8,
            color9 = terminalTheme.color9,
            color10 = terminalTheme.color10,
            color11 = terminalTheme.color11,
            color12 = terminalTheme.color12,
            color13 = terminalTheme.color13,
            color14 = terminalTheme.color14,
            color15 = terminalTheme.color15,
            isDark = terminalTheme.isDark,
        )
    )
    val composeScheme = TermuxUiColorScheme.toCompose(scheme)

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = composeScheme.surface.toArgb()
            val isDark = terminalTheme.isDark
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !isDark
                isAppearanceLightNavigationBars = !isDark
            }
        }
    }

    MaterialTheme(
        colorScheme = ColorScheme(
            primary = composeScheme.primary,
            onPrimary = composeScheme.onPrimary,
            primaryContainer = composeScheme.primaryContainer,
            onPrimaryContainer = composeScheme.onPrimaryContainer,
            secondary = composeScheme.primary,
            onSecondary = composeScheme.onPrimary,
            background = composeScheme.surface,
            onBackground = composeScheme.onSurface,
            surface = composeScheme.surface,
            onSurface = composeScheme.onSurface,
            surfaceVariant = composeScheme.surfaceVariant,
            onSurfaceVariant = composeScheme.onSurfaceVariant,
            outline = composeScheme.outline,
            error = composeScheme.error,
            onError = composeScheme.onError,
        ),
        content = content
    )
}
