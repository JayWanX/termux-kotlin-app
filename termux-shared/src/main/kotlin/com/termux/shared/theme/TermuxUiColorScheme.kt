package com.termux.shared.theme

import android.content.Context
import androidx.compose.ui.graphics.Color

/**
 * Derives the app's UI colour scheme from the selected [TerminalTheme], so the whole
 * interface (session panel, extra-keys row, settings, dialogs) follows the terminal theme
 * instead of the system light/dark mode.
 *
 * TerminalTheme carries a `background` and `foreground` plus a 16-colour ANSI palette.
 * We map them onto Material-style roles:
 *
 * - surface / onSurface     — from background / foreground
 * - primary / onPrimary     — from ANSI colour 4 (blue) or 6 (cyan), whichever reads better
 * - surfaceVariant / onSurfaceVariant — a tone on either side of background
 * - outline                 — a low-contrast border colour
 * - error / onError         — from ANSI colour 1 (red)
 */
object TermuxUiColorScheme {

    /** Build a Compose [Color] from an ARGB Long. */
    private fun toColor(argb: Long): Color = Color(argb.toInt())

    /**
     * The complete UI colour scheme derived from [theme].
     *
     * All values are opaque ARGB ints suitable for both XML resources (via ContextCompat)
     * and Compose (via Color(int)).
     */
    data class Scheme(
        /** Main surface behind panels, sheets, dialogs. */
        val surface: Int,
        /** Text and icons on [surface]. */
        val onSurface: Int,
        /** A slightly lighter/darker surface for cards and elevated containers. */
        val surfaceVariant: Int,
        /** Text on [surfaceVariant]. */
        val onSurfaceVariant: Int,
        /** Brand / primary accent. */
        val primary: Int,
        /** Text and icons on [primary]. */
        val onPrimary: Int,
        /** Container tinted with [primary] at low opacity. */
        val primaryContainer: Int,
        /** Text on [primaryContainer]. */
        val onPrimaryContainer: Int,
        /** Subdued text, secondary labels. */
        val onSurfaceMuted: Int,
        /** Hairline borders and dividers. */
        val outline: Int,
        /** Destructive actions. */
        val error: Int,
        /** Text on [error]. */
        val onError: Int,
    )

    /**
     * Derive [Scheme] from [theme].
     *
     * The terminal's own background becomes the app surface; its foreground becomes on-surface text.
     * Primary is ANSI colour 4 (blue) when the theme is dark, ANSI colour 6 (cyan) when light —
     * whichever gives the best contrast against the surface. Error is always ANSI colour 1 (red).
     */
    fun from(theme: TerminalTheme): Scheme {
        val bg = theme.background.toInt()
        val fg = theme.foreground.toInt()

        val isDark = theme.isDark

        // Primary: prefer ANSI colour 4 (blue) on dark themes, ANSI colour 6 (cyan) on light ones.
        val primary = if (isDark) theme.color4.toInt() else theme.color6.toInt()
        val onPrimary = if (luminance(primary) > 0.5) 0xFF000000 else 0xFFFFFFFF

        // Surface variant: a tone one step away from background.
        val surfaceVariant = if (isDark) shiftLuminance(bg, 0.10) else shiftLuminance(bg, -0.10)
        val onSurfaceVariant = if (luminance(surfaceVariant) > 0.5) 0xFF000000 else 0xFFFFFFFF

        // Muted text: foreground pulled toward the surface so it reads as secondary.
        val onSurfaceMuted = blendArgb(fg, bg, 0.55f)

        // Outline: very subtle, just enough to separate containers.
        val outline = if (isDark) blendArgb(fg, bg, 0.12f) else blendArgb(bg, fg, 0.12f)

        // Error from ANSI colour 1.
        val error = theme.color1.toInt()
        val onError = if (luminance(error) > 0.5) 0xFF000000 else 0xFFFFFFFF

        // Primary container: primary at low opacity over surface.
        val primaryContainer = blendArgb(primary, bg, 0.18f)
        val onPrimaryContainer = if (luminance(primaryContainer) > 0.5) 0xFF000000 else 0xFFFFFFFF

        return Scheme(
            surface = bg,
            onSurface = fg,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = onSurfaceVariant,
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            onSurfaceMuted = onSurfaceMuted,
            outline = outline,
            error = error,
            onError = onError,
        )
    }

    /** Relative luminance of an opaque ARGB colour, per WCAG. */
    private fun luminance(argb: Int): Double {
        val r = (argb shr 16 and 0xFF) / 255.0
        val g = (argb shr 8 and 0xFF) / 255.0
        val b = (argb and 0xFF) / 255.0
        fun channel(v: Double): Double =
            if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        return 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b)
    }

    /** Composite [foreground] over [background] at [alpha] (0..1), both opaque. */
    private fun blendArgb(foreground: Int, background: Int, alpha: Float): Int {
        val a = alpha.coerceIn(0f, 1f)
        fun channel(shift: Int): Int =
            Math.round(
                ((background shr shift and 0xFF) * (1 - a) +
                    (foreground shr shift and 0xFF) * a).toFloat()
            ).toInt()
        return (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    /** Shift luminance of [argb] toward white ([delta] > 0) or black ([delta] < 0). */
    private fun shiftLuminance(argb: Int, delta: Float): Int {
        val r = ((argb shr 16) and 0xFF) / 255.0
        val g = ((argb shr 8) and 0xFF) / 255.0
        val b = (argb and 0xFF) / 255.0
        fun shift(c: Double): Int = Math.round((c + delta).coerceIn(0.0, 1.0) * 255).toInt()
        return (shift(r + delta) shl 16) or (shift(g + delta) shl 8) or shift(b + delta)
    }

    /**
     * Compose [Color] equivalents of [Scheme], for use inside [TermuxTheme].
     */
    fun toCompose(scheme: Scheme): ComposeScheme =
        ComposeScheme(
            surface = Color(scheme.surface),
            onSurface = Color(scheme.onSurface),
            surfaceVariant = Color(scheme.surfaceVariant),
            onSurfaceVariant = Color(scheme.onSurfaceVariant),
            primary = Color(scheme.primary),
            onPrimary = Color(scheme.onPrimary),
            primaryContainer = Color(scheme.primaryContainer),
            onPrimaryContainer = Color(scheme.onPrimaryContainer),
            onSurfaceMuted = Color(scheme.onSurfaceMuted),
            outline = Color(scheme.outline),
            error = Color(scheme.error),
            onError = Color(scheme.onError),
        )

    /** Compose-side mirror of [Scheme]. */
    data class ComposeScheme(
        val surface: Color,
        val onSurface: Color,
        val surfaceVariant: Color,
        val onSurfaceVariant: Color,
        val primary: Color,
        val onPrimary: Color,
        val primaryContainer: Color,
        val onPrimaryContainer: Color,
        val onSurfaceMuted: Color,
        val outline: Color,
        val error: Color,
        val onError: Color,
    )
}

/** Terminal theme, mirrored here so this module has no dependency on the settings feature. */
data class TerminalTheme(
    val id: String,
    val name: String,
    val background: Long,
    val foreground: Long,
    val color0: Long,
    val color1: Long,
    val color2: Long,
    val color3: Long,
    val color4: Long,
    val color5: Long,
    val color6: Long,
    val color7: Long,
    val color8: Long,
    val color9: Long,
    val color10: Long,
    val color11: Long,
    val color12: Long,
    val color13: Long,
    val color14: Long,
    val color15: Long,
    val isDark: Boolean,
)
