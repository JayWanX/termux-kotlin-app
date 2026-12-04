package com.termux.app.styling

import com.termux.terminal.TerminalColorScheme
import com.termux.terminal.TextStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Properties

/**
 * The palette file this app writes must be one the terminal can read.
 *
 * `TerminalColorScheme.updateWith` throws on any key it does not recognise — it is stricter than most
 * properties parsers on purpose. So the keys and the `#RRGGBB` format are a contract between two modules
 * that do not reference each other, and it was previously upheld by hand in
 * `StylingManager.writeColorsFile`, which is where a typo would have reached a user as a terminal that
 * simply refused to load its colours.
 */
class ColorSchemeContractTest {

    private fun propertiesOf(scheme: ColorScheme): Properties {
        val props = Properties()
        scheme.toColorsProperties().forEach { (key, value) -> props.setProperty(key, value) }
        return props
    }

    @Test
    fun `every scheme the app offers can be parsed by the terminal`() {
        // Copying the file in, then reading it back: the same two steps the app performs.
        for (scheme in BuiltInColorSchemes.getAll()) {
            val parsed = TerminalColorScheme()
            parsed.updateWith(propertiesOf(scheme))

            assertEquals(
                "${scheme.name}: the terminal must read back the background it was given",
                scheme.background,
                parsed.mDefaultColors[TextStyle.COLOR_INDEX_BACKGROUND],
            )
            assertEquals(
                "${scheme.name}: the terminal must read back the foreground it was given",
                scheme.foreground,
                parsed.mDefaultColors[TextStyle.COLOR_INDEX_FOREGROUND],
            )
            assertEquals(
                "${scheme.name}: the terminal must read back the cursor it was given",
                scheme.cursor,
                parsed.mDefaultColors[TextStyle.COLOR_INDEX_CURSOR],
            )
        }
    }

    @Test
    fun `the sixteen ansi colours survive the round trip in order`() {
        // The indexes are the contract: `color1` has to be red everywhere, in the picker and in the
        // terminal. An off-by-one here would swap every colour in every prompt.
        for (scheme in BuiltInColorSchemes.getAll()) {
            val parsed = TerminalColorScheme()
            parsed.updateWith(propertiesOf(scheme))

            for (index in 0..15) {
                assertEquals(
                    "${scheme.name}: color$index must stay at index $index",
                    scheme.getColor(index),
                    parsed.mDefaultColors[index],
                )
            }
        }
    }

    @Test
    fun `the file names every role explicitly, including the cursor`() {
        // The app must not rely on the terminal deriving a cursor from the background: that derivation is
        // upstream's fallback for hand-written files, and depending on it would mean the picker's cursor
        // swatch and the terminal's cursor could differ. Writing all nineteen entries makes the file
        // self-contained.
        for (scheme in BuiltInColorSchemes.getAll()) {
            val colors = scheme.toColorsProperties()
            val expected = listOf("foreground", "background", "cursor") +
                (0..15).map { "color$it" }
            assertEquals(
                "${scheme.name}: every role must be written",
                expected.toSet(),
                colors.keys,
            )
            assertTrue(
                "${scheme.name}: the cursor must be visible against its own background",
                colors["cursor"] != colors["background"],
            )
        }
    }

    @Test
    fun `the catalogue has no duplicate names`() {
        // The picker keys its rows on the name and marks selection by it; a duplicate would select two rows
        // at once and write one palette under the other's label.
        val names = BuiltInColorSchemes.getAll().map { it.name }
        assertEquals("palette names must be unique", names.size, names.toSet().size)
    }

    @Test
    fun `every built-in scheme has a translated name`() {
        val missing = BuiltInColorSchemes.getAll()
            .filter { com.termux.app.ui.settings.LocalizedNames.colorSchemeNameRes(it.name) == null }
            .map { it.name }
        assertTrue(
            "these schemes would fall back to their English name in the picker: $missing",
            missing.isEmpty(),
        )
    }

    @Test
    fun `no scheme is a pure black or white collision for the other palette`() {
        // `TermuxUiColorScheme.isDarkBackground` is what picks the UI palette, and it uses WCAG luminance
        // against 0.5. A scheme near that threshold would flip the chrome on a rounding difference, so
        // every built-in must sit clearly on one side of it.
        for (scheme in BuiltInColorSchemes.getAll()) {
            val luminance = com.termux.shared.theme.TermuxUiColorScheme
                .relativeLuminance(scheme.background)
            assertTrue(
                "${scheme.name} sits at luminance $luminance, too close to the 0.5 threshold",
                luminance < 0.35 || luminance > 0.65,
            )
        }
    }
}
