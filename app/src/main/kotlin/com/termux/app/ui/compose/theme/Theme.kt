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
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.termux.app.terminal.TerminalPalette
import com.termux.shared.theme.TermuxUiColorScheme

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
 * Two ways in, in priority order:
 * - [palette]: a palette already resolved from the terminal's background. What the terminal-side
 *   screens pass, because they can read the live emulator.
 * - [isDarkPalette]: for screens that have no emulator — settings reads `colors.properties` directly,
 *   the same file and the same rule the terminal uses.
 * - neither: the dark palette, so a first frame never flashes white over a black terminal.
 *
 * There used to be a third way in, a stored `Theme` id resolved against a second palette catalogue. That
 * catalogue never reached `colors.properties`, so a screen themed by it could disagree with the terminal
 * behind it, and the settings screen did exactly that. It was removed with the catalogue.
 */
@Composable
fun TermuxTheme(
    palette: TermuxUiColorScheme.Scheme? = null,
    isDarkPalette: Boolean? = null,
    content: @Composable () -> Unit
) {
    val scheme = palette
        ?: isDarkPalette?.let { if (it) TermuxUiColorScheme.DARK else TermuxUiColorScheme.LIGHT }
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
        // Only the icon appearance is set here, not the bar's colour.
        //
        // Every activity in this app declares `android:windowTranslucentStatus="true"`, and under a
        // translucent bar the framework ignores `window.statusBarColor`: what the user sees is whatever is
        // painted behind the bar. Assigning it anyway is how a light styling screen ended up with a dark
        // strip behind the clock — the assignment looked like the fix, did nothing, and hid the real cause,
        // which was that the activity had picked its window theme before it knew the palette. The colour
        // now comes from what the screen actually paints.
        //
        // The icon flags do still apply under a translucent bar, so they are set — and keyed, not on a bare
        // `SideEffect`: during streaming the assistant panel recomposes once per token, and a window-level
        // call on each of those forced a decor redraw that read as flicker.
        LaunchedEffect(isDark) {
            val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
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
