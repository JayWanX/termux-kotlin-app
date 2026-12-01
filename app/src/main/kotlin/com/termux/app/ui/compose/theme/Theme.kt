package com.termux.app.ui.compose.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.termux.app.terminal.TerminalPalette
import com.termux.shared.theme.TermuxUiColorScheme
import com.termux.app.ui.settings.data.Theme as AppTheme

/**
 * The resolved palette, available as-is to composables.
 *
 * [MaterialTheme] only maps the roles Material needs, so a component that wants a role the app has but
 * Material does not — [TermuxUiColorScheme.Scheme.onSurfaceMuted] is the one that matters here — would
 * otherwise have to approximate it with an alpha, and then the Compose side and the XML side of the
 * same control would disagree by a few percent. Reading the palette itself keeps them equal.
 */
val LocalTermuxPalette = staticCompositionLocalOf { TermuxUiColorScheme.DARK }

/**
 * Compose theme for every screen in the app.
 *
 * There are two fixed palettes, one dark and one light, and the only thing taken from the terminal is
 * which of them applies. See [TermuxUiColorScheme] for why deriving the interface from the terminal's
 * ANSI colours was abandoned: those colours are tuned to be legible as terminal text and are neither
 * readable nor harmonious as UI accents.
 *
 * Three ways in, in priority order:
 * - [palette]: a palette already resolved from the terminal's background. What the terminal-side
 *   screens pass.
 * - [theme]: the selected theme definition, whose background decides dark or light. For screens with
 *   no live terminal, such as settings.
 * - neither: the dark palette, so a first frame never flashes white over a black terminal.
 */
@Composable
fun TermuxTheme(
    palette: TermuxUiColorScheme.Scheme? = null,
    theme: AppTheme? = null,
    content: @Composable () -> Unit
) {
    val scheme = palette
        ?: theme?.let { TerminalPalette.fromBackground(it.background) }
        ?: TerminalPalette.fallback

    val isDark = scheme.isDark
    val surface = Color(scheme.surface)
    val onSurface = Color(scheme.onSurface)
    val primary = Color(scheme.primary)
    val onPrimary = Color(scheme.onPrimary)
    val surfaceVariant = Color(scheme.surfaceVariant)
    val onSurfaceVariant = Color(scheme.onSurfaceVariant)
    val outline = Color(scheme.outline)

    val view = LocalView.current
    if (!view.isInEditMode) {
        // Keyed, not a bare `SideEffect`.
        //
        // `SideEffect` runs after *every* successful composition, and during streaming the assistant
        // panel recomposes once per token. Each of those runs assigned `window.statusBarColor` and
        // toggled the system bar appearance, which is a window-level operation: it can force the
        // decor view to redraw and, on some ROMs, to re-run its layout. The panel was therefore
        // doing window work dozens of times a second while text arrived, which is the "the panel and
        // the bubble keep flickering" report.
        //
        // `LaunchedEffect` with these two keys does that work only when the answer actually changes —
        // once per theme switch, which is what it is for.
        LaunchedEffect(surface, isDark) {
            val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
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
        outlineVariant = Color(TerminalPalette.withAlpha(scheme.outline, 0.55f)),
        error = Color(scheme.error),
        onError = Color(scheme.onError),
    )

    MaterialTheme(
        colorScheme = colorScheme,
        content = {
            CompositionLocalProvider(LocalTermuxPalette provides scheme, content = content)
        }
    )
}
