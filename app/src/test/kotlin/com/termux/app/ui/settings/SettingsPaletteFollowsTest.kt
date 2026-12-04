package com.termux.app.ui.settings

import com.termux.app.styling.BuiltInColorSchemes
import com.termux.app.terminal.TerminalPalette
import com.termux.shared.theme.TermuxUiColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The settings screen's colours must follow the palette that is applied, not the one that was applied when
 * the screen was created.
 *
 * The screen used to resolve the palette once in `onCreate` and pass the answer down as a constant, so
 * choosing a light palette while the screen was in front could not change it — nothing re-read
 * `colors.properties`, and the page kept the dark palette until the activity was destroyed. It now derives
 * the palette from the settings flow, which re-emits on the very write that applies it.
 *
 * These tests pin the two halves of that: the resolution rule the screen uses, and the decision about when a
 * change needs the window rebuilt rather than merely repainted.
 */
class SettingsPaletteFollowsTest {

    /** The palette the screen would paint with, given the name the store reports. */
    private fun paletteFor(name: String) =
        TerminalPalette.fromBackground(BuiltInColorSchemes.getByName(name)!!.background.toLong())

    @Test
    fun `a light palette resolves to the light UI palette`() {
        // If this were wrong, choosing Solarized Light would repaint the chooser in the dark palette and
        // the row would look like it had not applied — the exact complaint.
        listOf("Solarized Light").forEach { name ->
            assertTrue(
                "$name must resolve to the light palette",
                paletteFor(name).isDark.not(),
            )
        }
    }

    @Test
    fun `every built-in palette resolves to one of the two palettes`() {
        // There are two UI palettes and a dozen schemes; what varies between schemes is the terminal's own
        // colours, not the chrome. A scheme resolving to neither would paint the screen with something the
        // rest of the app does not have.
        BuiltInColorSchemes.getAll().forEach { scheme ->
            val palette = TerminalPalette.fromBackground(scheme.background.toLong())
            assertTrue(
                "${scheme.name} resolved to an unexpected palette",
                palette == TermuxUiColorScheme.DARK || palette == TermuxUiColorScheme.LIGHT,
            )
        }
    }

    @Test
    fun `switching between two dark palettes does not need a window rebuild`() {
        // The terminal is rebuilt on a family flip only. The UI has two palettes, so two dark schemes paint
        // identical chrome — recreating for them would flash the screen to show the same colours.
        val dracula = paletteFor("Dracula")
        val nord = paletteFor("Nord")
        assertEquals("two dark schemes must share the dark UI palette", dracula, nord)
    }

    @Test
    fun `switching a dark palette for a light one does need a window rebuild`() {
        // And this one *must* rebuild: the activity theme, the system-bar icon colours and the band behind
        // the translucent status bar are all resolved outside the composition. Repainting cannot reach them,
        // which is why the light theme once showed a dark strip.
        val dark = paletteFor("Dracula")
        val light = paletteFor("Solarized Light")
        assertNotEquals("a family flip must be detectable", dark.isDark, light.isDark)
    }

    @Test
    fun `the applied palette decides, not the system setting`() {
        // The rule is "what does the terminal behind this look like", not "what mode is the phone in".
        // The two disagree whenever a user picks a light terminal on a dark-mode phone, which is the case
        // this whole screen has to get right.
        val solarizedLight = BuiltInColorSchemes.getByName("Solarized Light")!!
        val palette = TerminalPalette.fromBackground(solarizedLight.background.toLong())
        assertEquals(
            "the light terminal must produce the light UI palette regardless of the system",
            TermuxUiColorScheme.LIGHT,
            palette,
        )
    }
}
