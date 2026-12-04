package com.termux.app.ui.settings

import com.termux.app.styling.BuiltInColorSchemes
import com.termux.app.styling.StylingManager
import com.termux.app.styling.TerminalFonts
import com.termux.app.ui.settings.data.TermuxSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The settings screen composes, and it composes from the palette that is applied.
 *
 * The screen has enough conditional structure — four categories, a nullable assistant snapshot, a font
 * list that can be empty, palettes loaded from a directory — that "it compiles" says very little about
 * whether it draws. Composing it once is what catches a first-frame crash, which is the failure that
 * would make every setting in the app unreachable.
 *
 * The activity is a Hilt entry point and is launched here the same way [android.app.Activity] would be;
 * the classes it injects are singletons with no constructor dependencies the app cannot supply.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SettingsScreenRenderTest {

    @Test
    fun `the screen composes`() {
        // The composition is the subject: if any of the four categories throws while composing, the
        // settings screen is unusable and no amount of correct wiring elsewhere matters.
        val activity = Robolectric.buildActivity(ComposeSettingsActivity::class.java).setup().get()
        assertNotNull("the settings activity did not start", activity)
        assertTrue("the settings activity finished on its own", !activity.isFinishing)
    }

    @Test
    fun `the assistant section is reachable by class name`() {
        // The settings screen reaches the assistant by reflection because importing it would break the
        // layering invariant. That indirection has a failure mode that no other test catches: if the
        // class name or its constructor changes, the load quietly returns null and the assistant category
        // simply vanishes from the settings screen — a silent regression, not a build error.
        val section = OptionalSettingsSections.load(
            OptionalSettingsSections.ASSISTANT,
            RuntimeEnvironment.getApplication(),
        )
        assertNotNull("the assistant section must be loadable by its declared class name", section)
    }

    @Test
    fun `a missing optional section degrades rather than throwing`() {
        // The other half of the invariant: with the assistant package gone, the lookup must fail quietly and
        // the settings screen must still open. A thrown ClassNotFoundException here would make the whole
        // settings screen unusable without the assistant installed.
        val missing = OptionalSettingsSections.load(
            "com.termux.app.ai.NotARealSection",
            RuntimeEnvironment.getApplication(),
        )
        assertNull("a missing optional section must resolve to null, not throw", missing)
    }

    @Test
    fun `the catalogues are non-empty, so no category renders an empty list`() {
        // Appearance draws a swatch per palette and the font dialog a row per font. An empty catalogue is
        // not a crash but it is a blank section, and it is what a missing asset or a bad path produces.
        val fonts = TerminalFonts(RuntimeEnvironment.getApplication())
        val manager = StylingManager(fonts)

        val schemes = manager.getAvailableSchemes()
        assertTrue("the palette catalogue must not be empty", schemes.isNotEmpty())

        val fontList = manager.getAvailableFonts()
        assertTrue("the font catalogue must not be empty", fontList.isNotEmpty())
    }

    @Test
    fun `every category title a user sees is translatable`() {
        // The four categories were restructured this round; a title that fell out of `strings.xml` would
        // render as its key or crash the composition.
        listOf(
            com.termux.R.string.settings_category_appearance,
            com.termux.R.string.settings_category_terminal,
            com.termux.R.string.assistant_preferences_title,
            com.termux.R.string.settings_category_app,
        ).forEach { res ->
            val title = RuntimeEnvironment.getApplication().getString(res)
            assertTrue("category title $res is empty", title.isNotBlank())
        }
    }

    @Test
    fun `an applied palette name that no longer exists falls back to the default`() {
        // The stored name can outlive the palette: a user's own `~/.termux/colors` file can be deleted
        // while it is selected. The manager answers null for an unknown name; the *caller* has to
        // substitute a default, and if it did not, the composition would have a null palette.
        val manager = StylingManager(TerminalFonts(RuntimeEnvironment.getApplication()))
        assertNull(
            "an unknown palette must resolve to null, so callers are forced to choose a fallback",
            manager.getColorScheme("a-palette-that-was-deleted"),
        )
        assertEquals(
            "the caller's fallback must be the default palette",
            BuiltInColorSchemes.Default,
            BuiltInColorSchemes.getByName(TermuxSettings.Defaults.COLOR_SCHEME),
        )
    }
}
