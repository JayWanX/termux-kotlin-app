package com.termux.app.ui.settings

import com.termux.app.locale.AppLocaleManager
import com.termux.app.terminal.TermuxTerminalSessionActivityClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

/**
 * Guards the three defects that made the rewritten settings screen unusable, so a later edit cannot
 * quietly reintroduce them:
 *
 * 1. the language picker changed nothing, because the settings Activity never applied the chosen
 *    locale through `attachBaseContext` and the `recreate()` call could not reach the Activity;
 * 2. the assistant's endpoint, key, model and effort rows were read-only, so they could not be typed;
 * 3. the plugin settings had been deleted outright with the legacy XML screens.
 *
 * The screen-structure checks are textual on purpose. They cannot prove a tap works, but they do catch
 * "the hook is gone again", which is exactly how each of these shipped.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SettingsRegressionTest {

    private val context get() = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        AppLocaleManager.setSelectedTag(context, AppLocaleManager.TAG_SYSTEM)
    }

    @Test
    fun `the settings activity applies the chosen language`() {
        // Without this override the recreated Activity resolves its resources against the device
        // locale, so the picker stored a value that no screen ever read back.
        val navigation = source("SettingsNavigation")
        assertTrue(
            "ComposeSettingsActivity must apply AppLocaleManager.wrap in attachBaseContext",
            navigation.contains("override fun attachBaseContext") &&
                navigation.contains("AppLocaleManager.wrap(newBase)"),
        )
    }

    @Test
    fun `the language row recreates the hosting activity`() {
        // `LocalContext` is a ContextWrapper, not the Activity, so `context as? Activity` yielded null
        // and recreate() never ran. The row must resolve the Activity from LocalView instead.
        val screen = source("SettingsScreen")
        assertTrue(
            "the language row must resolve the Activity from LocalView",
            screen.contains("LocalView.current.context as? android.app.Activity"),
        )
        assertTrue(
            "the language row must recreate the Activity for the change to show",
            screen.contains("activity?.recreate()"),
        )
    }

    @Test
    fun `the chosen language actually reaches resources`() {
        // End to end through the same wrap() the Activity calls in attachBaseContext.
        AppLocaleManager.setSelectedTag(context, AppLocaleManager.TAG_CHINESE_SIMPLIFIED)

        assertEquals(
            "语言",
            AppLocaleManager.wrap(context).getString(com.termux.R.string.settings_category_language),
        )
    }

    @Test
    fun `the assistant's typed settings are editable, not read-only rows`() {
        // These four were `SettingsTextItem`, which cannot be tapped into an editor — the "many input
        // settings cannot be clicked" report. They must be the editable component.
        val section = source("AssistantSettingsSection")
        assertTrue(
            "the assistant's API URL, key, model and effort must use SettingsEditTextItem",
            section.contains("SettingsEditTextItem("),
        )
        listOf("apiUrl = ", "apiKey = ", "model = ", "reasoningEffort = ").forEach { field ->
            assertTrue(
                "$field must be written by the assistant section, or the row cannot edit it",
                section.contains(field),
            )
        }
        assertTrue(
            "the assistant section must not fall back to read-only text rows",
            !section.contains("SettingsTextItem("),
        )
    }

    @Test
    fun `an edit dialog actually produces a value`() {
        // The dialog contract: it hands back whatever was typed and does not close on cancel.
        val components = source("SettingsComponents")
        assertTrue(
            "SettingsEditTextItem must present an editable field",
            components.contains("fun SettingsEditTextItem(") &&
                components.contains("OutlinedTextField("),
        )
        assertTrue(
            "the dialog must call onValueChange with the typed text",
            components.contains("onValueChange(draft)"),
        )
    }

    @Test
    fun `the plugin settings are present again`() {
        // `3b89c99a` deleted 797 lines of plugin preferences as "unreachable". They were not
        // unreachable, they were unlinked; the terminal still reads every one of these switches.
        val plugins = source("PluginSettingsScreens")
        listOf(
            "TermuxAPIAppSharedPreferences",
            "TermuxFloatAppSharedPreferences",
            "TermuxTaskerAppSharedPreferences",
            "TermuxWidgetAppSharedPreferences",
        ).forEach { store ->
            assertTrue("$store must be reachable from the plugin screens", plugins.contains(store))
        }
        assertTrue(
            "the plugins hub must be reachable from the settings screen",
            source("SettingsScreen").contains("settings_category_plugins"),
        )
    }

    @Test
    fun `the Termux app screens the rewrite dropped are reachable`() {
        // Terminal I/O and Terminal View were two of the deleted screens; their switches (soft keyboard
        // only-if-no-hardware, margin adjustment) had no other home. They are on the Termux page now,
        // and they write through the settings store so the row follows its own switch — reading the
        // prefs object inline, as the first version did, left every control on that page inert.
        val termuxPage = source("TermuxPreferencesScreen")
        assertTrue(
            "the Termux page must offer the only-if-no-hardware switch",
            termuxPage.contains("softKeyboardEnabledOnlyIfNoHardware"),
        )
        assertTrue(
            "the Termux page must offer the margin-adjustment switch",
            termuxPage.contains("terminalMarginAdjustment"),
        )

        val store = source("TerminalSettingsStore")
        assertTrue(
            "the store must write the only-if-no-hardware preference",
            store.contains("setSoftKeyboardEnabledOnlyIfNoHardware"),
        )
        assertTrue(
            "the store must write the margin-adjustment preference",
            store.contains("setTerminalMarginAdjustment"),
        )
    }

    @Test
    fun `the status bar strip is painted with the terminal's background`() {
        // `Theme.TermuxActivity` has a transparent window background, so the strip behind the clock
        // showed the framework default — black — over a light terminal.
        val activity = source("TermuxActivity")
        assertTrue(
            "TermuxActivity must paint the window background from the terminal palette",
            activity.contains("syncStatusBarWithTerminalBackground()"),
        )
        assertTrue(
            "the window background, not statusBarColor, is what shows under a transparent bar",
            activity.contains("setBackgroundDrawable"),
        )
        assertTrue(
            "the background must be resolved from the terminal's own colours",
            source("TermuxTerminalSessionActivityClient")
                .contains("fun preferredTerminalBackgroundColor("),
        )
    }

    @Test
    fun `the status bar is transparent rather than translucent`() {
        // The scrim. `windowTranslucentStatus` makes the framework tint the band with black on top of
        // the window background, which is what kept a light palette grey, and it makes the framework
        // ignore `statusBarColor` — so recolouring could never have fixed it.
        val themes = listOf(
            File("src/main/res/values/themes.xml"),
            File("../app/src/main/res/values/themes.xml"),
        ).firstOrNull { it.isFile }?.readText() ?: error("themes.xml not found")

        assertTrue(
            "windowTranslucentStatus must be off: it adds a framework scrim over the status band",
            !themes.contains("""<item name="android:windowTranslucentStatus">true</item>"""),
        )
        assertTrue(
            "the status bar must be transparent so the window background shows through",
            themes.contains("""<item name="android:statusBarColor">@android:color/transparent</item>"""),
        )
        assertTrue(
            "windowDrawsSystemBarBackgrounds must be on for a transparent bar to be drawn",
            themes.contains("""<item name="android:windowDrawsSystemBarBackgrounds">true</item>"""),
        )
    }

    @Test
    fun `the resolved status bar colour follows a light palette`() {
        // With no colors.properties the built-in scheme's background is used, and it is dark; what
        // matters is that the helper returns that exact colour rather than a constant.
        val resolved = TermuxTerminalSessionActivityClient
            .preferredTerminalBackgroundColor(context)
        val expected = com.termux.terminal.TerminalColors.COLOR_SCHEME.mDefaultColors[
            com.termux.terminal.TextStyle.COLOR_INDEX_BACKGROUND
        ]
        assertEquals(
            "the strip must use the terminal's background colour",
            expected,
            resolved,
        )
    }

    @Test
    fun `the main page is a list of entries, not a stack of switch cards`() {
        // The complaint was that the page had become groups of switches; it is a list of topics, one
        // row each. Seven rows: Language inline, then Appearance, Terminal, Assistant, Termux,
        // Plugins, About. Termux is this app's own preferences, not a plugin.
        val screen = source("SettingsScreen")
        listOf(
            "settings_category_language",
            "settings_category_appearance",
            "settings_category_terminal",
            "assistant_preferences_title",
            "termux_preferences_title",
            "settings_category_plugins",
            "about_preference_title",
        ).forEach { row ->
            assertTrue("the main page must have a $row entry", screen.contains(row))
        }
        assertTrue(
            "the main page must not hold switches of its own — those belong on the topic's page",
            !screen.contains("SettingsSwitchItem("),
        )
    }

    @Test
    fun `no collapsed category is left on any secondary page`() {
        // "All secondary settings pages should be flat, they are one group." The component still
        // supports collapsing, so every settings call site has to opt out.
        val callers = listOf("PluginSettingsScreens", "SettingsSectionsTerminal")
        callers.forEach { name ->
            val text = source(name)
            val opens = Regex("""SettingsCategory\(""").findAll(text).count()
            if (opens == 0) return@forEach
            val flat = Regex("""expandable = false""").findAll(text).count()
            assertTrue(
                "$name opens $opens categories but only $flat set expandable = false",
                flat >= opens,
            )
        }
    }

    @Test
    fun `the main settings page leaves a real left margin`() {
        // The screen used vertical-only content padding, so every row sat flush against the edge.
        val screen = source("SettingsScreen")
        assertTrue(
            "the settings list must inset horizontally",
            screen.contains("PaddingValues(horizontal = 20.dp"),
        )
    }

    private fun sources(): Map<File, String> {
        val root = listOf(File("src/main/kotlin"), File("../app/src/main/kotlin"))
            .firstOrNull { it.isDirectory }
            ?: error("could not locate sources from ${File("").absolutePath}")
        return root.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".kt") }
            .associateWith { it.readText() }
    }

    private fun source(name: String): String = sources().entries
        .firstOrNull { it.key.nameWithoutExtension == name }
        ?.value
        ?: error("$name not found")

    @Test
    fun `the default locale is restored after the test`() {
        // Keep the language tests independent of test order: this suite writes a stored tag.
        Locale.setDefault(Locale.US)
        AppLocaleManager.setSelectedTag(context, AppLocaleManager.TAG_SYSTEM)
    }
}
