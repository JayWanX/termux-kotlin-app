package com.termux.app.ui.compose.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.termux.app.ui.settings.data.Theme as AppTheme
import com.termux.shared.theme.TerminalTheme
import com.termux.shared.theme.TermuxUiColorScheme

/**
 * Compose theme driven by the selected terminal theme rather than the system light/dark mode.
 *
 * All colours (surface, primary, outline, …) are derived from the active [AppTheme],
 * so the whole interface shifts with the terminal's colours instead of following Android's
 * night-mode toggle.
 *
 * The derivation itself lives in [TermuxUiColorScheme], in `termux-shared`, which returns plain ARGB
 * ints and therefore needs no Compose dependency. Wrapping them in [Color] happens here, in the module
 * that already ships Compose.
 */
@Composable
fun TermuxTheme(
    theme: AppTheme? = null,
    content: @Composable () -> Unit
) {
    // Fall back to the built-in Dark Steel theme while the active theme is still resolved. The app is
    // dark by default, so a transient light flash would be the more jarring choice.
    val terminalTheme = theme ?: AppTheme.DARK_STEEL

    val scheme = TermuxUiColorScheme.from(
        TerminalTheme(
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

    val isDark = terminalTheme.isDark
    val surface = Color(scheme.surface)
    val onSurface = Color(scheme.onSurface)
    val primary = Color(scheme.primary)
    val onPrimary = Color(scheme.onPrimary)
    val surfaceVariant = Color(scheme.surfaceVariant)
    val onSurfaceVariant = Color(scheme.onSurfaceVariant)
    val outline = Color(scheme.outline)

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = surface.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !isDark
                isAppearanceLightNavigationBars = !isDark
            }
        }
    }

    // Start from Material's own scheme for this light/dark family and override only the roles the app
    // reads. ColorScheme has no default arguments, so building one from scratch would mean naming all
    // 34 roles; inheriting them keeps the roles we do not care about sane instead of arbitrary.
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    val colorScheme = base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = Color(scheme.primaryContainer),
        onPrimaryContainer = Color(scheme.onPrimaryContainer),
        secondary = primary,
        onSecondary = onPrimary,
        secondaryContainer = surfaceVariant,
        onSecondaryContainer = onSurfaceVariant,
        tertiary = primary,
        onTertiary = onPrimary,
        background = surface,
        onBackground = onSurface,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceVariant,
        surfaceTint = primary,
        outline = outline,
        outlineVariant = outline,
        error = Color(scheme.error),
        onError = Color(scheme.onError),
    )

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
