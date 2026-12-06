package com.termux.app.styling

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Guards against settings that are written and never read.
 *
 * Two switches shipped inert — "Bold text" and "Cursor blink" — and the audit that followed found the
 * problem was systemic: the settings screen wrote a DataStore the terminal never consulted, so most of its
 * switches saved a value nothing looked at. The styling screen had the same defect from the other side: it
 * wrote `colors.properties` correctly but read its own checkmarks from a DataStore, and the function that
 * was supposed to load them back had no callers at all.
 *
 * The scan is textual on purpose. It cannot prove behaviour, only that the wiring exists; "a key with
 * literally zero readers", "a write with no reader", and "a screen with no entry point" are exactly what it
 * catches, and those were the whole bug class.
 */
class SettingsWiringTest {

    private fun sourceRoot(): File {
        val candidates = listOf(File("src/main/kotlin"), File("../app/src/main/kotlin"))
        return candidates.firstOrNull { it.isDirectory }
            ?: error("could not locate sources from ${File("").absolutePath}")
    }

    private fun sources(): Map<File, String> = sourceRoot().walkTopDown()
        .filter { it.isFile && it.name.endsWith(".kt") }
        .associateWith { it.readText() }

    private fun source(name: String): String = sources().entries
        .firstOrNull { it.key.nameWithoutExtension == name }
        ?.value
        ?: error("$name not found")

    private fun store(): String = source("TerminalSettingsStore")

    @Test
    fun `there is exactly one settings store`() {
        // The bug was three stores with no bridge. A second one reappearing is the regression to catch.
        val files = sources().keys.map { it.nameWithoutExtension }
        assertTrue(
            "SettingsDataStore reappeared; settings must live in TerminalSettingsStore only",
            "SettingsDataStore" !in files,
        )
        assertTrue(
            "TerminalSettingsRepository reappeared; it was a second unused DataStore",
            "TerminalSettingsRepository" !in files,
        )
        assertTrue(
            "a styling DataStore reappeared; the styling screen must read the one settings store",
            !sources().any { (file, text) ->
                file.nameWithoutExtension != "SettingsWiringTest" &&
                    text.contains("""preferencesDataStore(name = "termux_styling")""")
            },
        )
    }

    @Test
    fun `there is exactly one palette catalogue`() {
        // There were two: `BuiltInColorSchemes`, whose entries reach `colors.properties`, and a `Theme`
        // catalogue whose entries reached nothing. The settings screen picked from the second one, so its
        // choice could never be seen in the terminal.
        assertTrue(
            "the second palette catalogue reappeared (settings/data/Theme.kt)",
            sources().keys.none { it.invariantSeparatorsPath.contains("ui/settings/data/Theme.kt") },
        )
        assertTrue(
            "a second catalogue reappeared (BUILT_IN_THEMES)",
            !sources().any { (file, text) ->
                file.nameWithoutExtension != "SettingsWiringTest" && text.contains("BUILT_IN_THEMES")
            },
        )
    }

    @Test
    fun `every terminal setting is written where the terminal reads it`() {
        // Each setter must reach TermuxAppSharedPreferences, termux.properties, colors.properties or
        // ~/.termux/font.ttf — never only a DataStore.
        val body = store()
        val setters = mapOf(
            "setFontSize" to "prefs?.setFontSize",
            "setSoftKeyboardEnabled" to "prefs?.setSoftKeyboardEnabled",
            "setKeepScreenOn" to "prefs?.setKeepScreenOn",
            "setToolbarVisible" to "prefs?.setShowTerminalToolbar",
            "setCursorBlink" to "KEY_TERMINAL_CURSOR_BLINK_RATE",
            "setCursorStyle" to "KEY_TERMINAL_CURSOR_STYLE",
            "setBell" to "KEY_BELL_BEHAVIOUR",
            "setBackKeyBehavior" to "KEY_BACK_KEY_BEHAVIOUR",
            "setVolumeKeysBehavior" to "KEY_VOLUME_KEYS_BEHAVIOUR",
            "setMargins" to "KEY_TERMINAL_MARGIN_HORIZONTAL",
            "setFont" to "fonts.install",
        )
        setters.forEach { (setter, marker) ->
            // The argument list is part of the search: `fun setFont` would match `fun setFontSize` first,
            // which is how this test once "passed" for a setter it had not actually inspected.
            val scoped = body.substringAfter("fun $setter(")
            assertTrue("$setter not found in TerminalSettingsStore", scoped.isNotEmpty())
            val end = scoped.indexOf("\n    suspend fun ", startIndex = 1)
                .takeIf { it > 0 } ?: scoped.length
            assertTrue(
                "$setter must write $marker — the terminal does not read a DataStore",
                scoped.substring(0, end).contains(marker),
            )
        }
    }

    @Test
    fun `every write announces the change`() {
        // Forgetting the broadcast is precisely how colour and font changes used to need a restart. Every
        // write goes through one helper, so this checks that the helper does it exactly once.
        val body = store()
        assertTrue(
            "writes must go through the broadcasting helper",
            body.contains("ACTION_RELOAD_STYLE"),
        )
        assertEquals(
            "the broadcast belongs in one place, not per setter",
            1,
            Regex("sendBroadcast").findAll(body).count(),
        )
    }

    @Test
    fun `the blink rate is inside the range the renderer accepts`() {
        // Outside TERMINAL_CURSOR_BLINK_RATE_MIN..MAX the renderer silently disables blinking, which is
        // indistinguishable from the switch not working at all.
        val body = store()
        val rate = Regex("""CURSOR_BLINK_RATE_MS\s*=\s*(\d+)""").find(body)
            ?.groupValues?.get(1)?.toIntOrNull()
            ?: error("CURSOR_BLINK_RATE_MS not found")
        assertTrue(
            "blink rate $rate must be within " +
                "${com.termux.view.TerminalView.TERMINAL_CURSOR_BLINK_RATE_MIN}.." +
                "${com.termux.view.TerminalView.TERMINAL_CURSOR_BLINK_RATE_MAX}",
            rate in com.termux.view.TerminalView.TERMINAL_CURSOR_BLINK_RATE_MIN..
                com.termux.view.TerminalView.TERMINAL_CURSOR_BLINK_RATE_MAX,
        )
    }

    @Test
    fun `the blink default matches the terminal's`() {
        // The switch defaulted to ON while `terminal-cursor-blink-rate` was absent from the properties file
        // and therefore 0 — so the row showed ON over a cursor that was not blinking, and one tap appeared
        // to turn blinking off rather than on.
        val default = Regex("""const val CURSOR_BLINK = (true|false)""")
            .find(source("TermuxSettings"))
            ?.groupValues?.get(1)
            ?: error("CURSOR_BLINK default not found")

        assertEquals(
            "the switch default must agree with the terminal's own default blink rate",
            com.termux.shared.termux.settings.properties.TermuxPropertyConstants
                .DEFAULT_IVALUE_TERMINAL_CURSOR_BLINK_RATE > 0,
            default.toBoolean(),
        )
    }

    @Test
    fun `coming back from a styling screen reloads everything`() {
        // The return path used to call the two clients' reload hooks by hand and nothing else. Those cover
        // colours, font, cursor and text size, but **not** the toolbar's visibility, the margins, the
        // toolbar height or the extra-keys caps — those live only inside `reloadActivityStyling`. So a
        // switch for any of them appeared to do nothing until the app restarted.
        val onStart = source("TermuxActivity").substringAfter("override fun onStart()")
            .substringBefore("override fun onResume()")
        assertTrue(
            "onStart must run the full reload, or toolbar/margins/height stay stale",
            onStart.contains("reloadActivityStyling(recreateActivity = false)"),
        )

        // And the full reload must still cover what the hand-written version covered, so the fix cannot
        // be "call the big one" while the big one silently lost a hook.
        val reload = source("TermuxActivity").substringAfter("private fun reloadActivityStyling(")
        assertTrue(
            "reloadActivityStyling must reload the session client, or colours and fonts stay stale",
            reload.contains("mTermuxTerminalSessionActivityClient?.onReloadActivityStyling()"),
        )
        assertTrue(
            "reloadActivityStyling must reload the view client, or the cursor and text size stay stale",
            reload.contains("mTermuxTerminalViewClient?.onReloadActivityStyling()"),
        )
        assertTrue(
            "reloadActivityStyling must re-apply the toolbar's visibility",
            reload.contains("applyTerminalToolbarVisibility()"),
        )
    }

    @Test
    fun `a flipped palette family rebuilds the window`() {
        // Extra keys, the composer and the popup menus resolve their colours from activity-theme attributes
        // in `onCreate`. Reloading properties cannot repaint them, so a dark-to-light scheme change used to
        // leave them in the old palette until the app was restarted.
        assertTrue(
            "onStart must rebuild the activity when the palette family changes",
            source("TermuxActivity").contains("recreateIfPaletteFamilyChanged()"),
        )
    }

    @Test
    fun `there is only one settings screen`() {
        // A standalone styling activity used to hold a second copy of the palette picker and the
        // font-size slider. The two copies disagreed about the slider's range — 8–32 with 23 steps, and
        // 6–42 with 35 — so the same setting had two answers depending on which screen you opened. One
        // screen is what makes that class of disagreement impossible rather than merely fixed.
        assertTrue(
            "a second settings surface reappeared (StylingActivity)",
            sources().keys.none { it.nameWithoutExtension == "StylingActivity" },
        )
        assertTrue(
            "a second settings surface reappeared (StylingTabs)",
            sources().keys.none { it.nameWithoutExtension == "StylingTabs" },
        )

        val manifest = java.io.File("src/main/AndroidManifest.xml")
            .takeIf { it.isFile }
            ?: java.io.File("../app/src/main/AndroidManifest.xml")
        assertTrue("manifest not found", manifest.isFile)
        assertTrue(
            "the styling activity is still registered in the manifest",
            !manifest.readText().contains("StylingActivity"),
        )
    }

    @Test
    fun `the palette is applied through the settings store`() {
        // It used to go through `StylingManager.setColorScheme`, which wrote `colors.properties` and then
        // recorded the name in its own DataStore — two writers, one reader, and the reader was the wrong
        // one.
        val viewModel = source("SettingsViewModel")
        assertTrue(
            "the settings view model must apply a palette through the store",
            viewModel.contains("settingsStore.setColorScheme("),
        )
        assertTrue(
            "the styling manager must not keep a second writer",
            !source("StylingManager").contains("fun setColorScheme("),
        )
    }

    @Test
    fun `the settings screen colours itself from the store, not from a value read once`() {
        // The activity resolved `preferredPaletteIsDark` in `onCreate` and passed the answer as a constant,
        // so choosing a palette while this screen was in front could not change it: nothing re-read the
        // file. The palette now comes from the settings flow, which re-emits on the write that applies it.
        val navigation = source("SettingsNavigation")
        assertTrue(
            "the screen must derive its palette from the settings flow",
            navigation.contains("settingsStore.settingsFlow"),
        )
        assertTrue(
            "the window background must follow the palette, or the strip behind the status bar keeps the " +
                "old one",
            navigation.contains("setBackgroundDrawable"),
        )
    }

    @Test
    fun `settings remain reachable when the toolbar is off`() {
        // The toolbar's MORE key was the only touch route into settings, and "show toolbar" is itself a
        // setting — so switching it off removed the only way to switch it back on.
        assertTrue(
            "the session panel must offer an entry into settings",
            source("SessionListPanelView").contains("onOpenSettings"),
        )
        assertTrue(
            "the activity must re-apply the toolbar's visibility on reload",
            source("TermuxActivity").contains("applyTerminalToolbarVisibility"),
        )
    }

    @Test
    fun `the font catalogue is not a field waiting for an injector`() {
        // It carried `@Inject` on a class that is not a Hilt entry point, so nothing ever assigned it: the
        // field stayed null, its one use site threw every time, and a `catch (Exception)` absorbed the NPE.
        // The symptom was "the font never changes" rather than a crash, which is why it survived a round.
        val activity = source("TermuxActivity")
        assertTrue(
            "TermuxActivity is not a Hilt entry point; a @Inject field there is never populated",
            // The annotation as code, not the word in the explanation that records why it is gone.
            !Regex("""^\s*@(javax\.inject\.)?Inject\s*$""", RegexOption.MULTILINE).containsMatchIn(activity),
        )
        assertTrue(
            "the catalogue must be constructed here",
            activity.contains("com.termux.app.styling.TerminalFonts("),
        )
        assertTrue(
            "the font call must not be swallowed again",
            !source("TermuxTerminalSessionActivityClient")
                .contains("Error in checkForFontAndColors"),
        )
    }

    @Test
    fun `the font size has one range`() {
        // Two screens once offered this setting with different ranges and different step counts — 8–32 with
        // 23 steps on one and 6–42 with 35 on the other. The appearance screen is now the only place that
        // defines it, so the rule is "exactly one 8f..32f definition in the whole tree". Other sliders
        // (margins, toolbar height) have their own legitimate ranges and must not count as duplicates.
        val offenders = sources().filter { (file, text) ->
            Regex("""valueRange\s*=\s*8f?\s*\.\.\s*32f?""")
                .containsMatchIn(text) &&
                file.nameWithoutExtension != "SettingsWiringTest"
        }.keys.map { it.name }
        assertEquals(
            "the font-size range must be defined exactly once, found in: $offenders",
            listOf("AppearanceScreen.kt"),
            offenders,
        )
    }

    @Test
    fun `settings code does not import the assistant`() {
        // The project's layering invariant, checked here as well as by `scripts/check-layering.sh`: delete
        // `com.termux.app.ai` and the app still compiles and runs. Writing the assistant's nine settings
        // into the settings screen would have made neutral settings code depend on the assistant, and it
        // did — the CI layering step rejected it before a single test ran.
        //
        // Only real `import` statements are considered, so the explanations in the section that document the
        // dependency are not false positives.
        val offenders = sources().filter { (file, text) ->
            file.invariantSeparatorsPath.contains("ui/settings/") &&
                Regex("""^\s*import\s+com\.termux\.app\.ai\.""", RegexOption.MULTILINE)
                    .containsMatchIn(text)
        }.keys.map { it.name }

        assertTrue(
            "the settings screen must not import the assistant — delete the ai package must still build: $offenders",
            offenders.isEmpty(),
        )
    }

    @Test
    fun `the assistant category is reached by class name, not import`() {
        // The mechanism that keeps the invariant: the section lives in the `ai` package and is looked up
        // reflectively by its fully-qualified name, exactly as the old `root_preferences.xml` named
        // `AssistantPreferencesFragment`. A string there is not an import, so deleting the package degrades
        // to "no assistant category" rather than a broken build.
        val navigation = source("SettingsScreens")
        assertTrue(
            "the assistant category must be loaded by class name",
            navigation.contains("OptionalSettingsSections.load("),
        )

        val section = sources().entries
            .firstOrNull { it.key.nameWithoutExtension == "AssistantSettingsSection" }
            ?.value
            ?: error("AssistantSettingsSection not found")
        assertTrue(
            "the assistant section must live in the ai package, so it is deleted with it",
            section.contains("class AssistantSettingsSection"),
        )
    }

    @Test
    fun `settings with no consumer stay removed`() {
        // Line spacing, ligatures and dynamic colour had no reader in the renderer or anywhere else. They
        // were removed rather than wired to nothing; a reappearance means a switch that lies.
        val removed = listOf("lineSpacing", "ligaturesEnabled", "dynamicColors", "scrollSensitivity")
        val offenders = sources().filter { (file, text) ->
            // The screen that owns them is excluded only if it is the one being checked for leftovers.
            removed.any { text.contains(it) } && file.nameWithoutExtension != "SettingsWiringTest"
        }.keys.map { it.name }
        assertTrue(
            "removed settings reappeared in $offenders",
            offenders.isEmpty(),
        )
    }

    @Test
    fun `both side panels read one set of gesture constants`() {
        // The two edges kept separate copies of the same four numbers. They happened to agree, but
        // nothing made them, so retuning one side left the other behind — and a user reading that as
        // "the right edge is harder to trigger" was describing a real asymmetry the constants did not
        // express.
        val shared = source("SideEdgeGesture")
        listOf(
            "EDGE_ZONE_DP",
            "OPEN_THRESHOLD_DP",
            "MAX_DRIFT_DP",
            "MAX_VERTICAL_TO_HORIZONTAL",
        ).forEach { constant ->
            assertTrue("SideEdgeGesture must define $constant", shared.contains("const val $constant"))
        }

        listOf("SessionListPanelController").forEach { name ->
            val body = source(name)
            assertTrue(
                "$name must read the shared gesture constants rather than declare its own",
                body.contains("SideEdgeGesture."),
            )
        }
        assertTrue(
            "the assistant's edge tuning must read the shared constants too",
            source("TermuxActivity").contains("SideEdgeGesture."),
        )
    }

    @Test
    fun `the font size is converted between sp and the terminal's pixels`() {
        // The terminal stores pixels (`Paint.textSize` takes them directly, and its default is
        // `12 * dip`); the slider and its label speak in sp. Rendering the stored number as sp drew 33
        // as "33sp", and storing the slider's number as-is wrote 16 pixels — the same setting was wrong
        // in both directions, by the display density.
        val appearance = source("AppearanceScreen")
        assertTrue(
            "the stored pixel size must be divided by the density before it is shown",
            appearance.contains("(currentSize / density)"),
        )
        assertTrue(
            "the slider's sp must be multiplied by the density before it is written",
            appearance.contains("(previewSp * density)"),
        )
    }

    @Test
    fun `the assistant's preset row is a radio list, not a rotate-in-place row`() {
        // Rotating had two defects: with a single usable preset it wrote nothing at all, because
        // `Custom` has an empty URL and the old code skipped empty presets — so the row looked dead —
        // and one tap silently changed two other fields.
        val section = sources().entries
            .first { it.key.nameWithoutExtension == "AssistantSettingsSection" }
            .value
        assertTrue(
            "the preset must be chosen from a list",
            section.contains("SettingsChoiceItem("),
        )
        assertTrue(
            "choosing a preset must apply it explicitly",
            section.contains("applyPreset("),
        )
    }

    @Test
    fun `the chosen preset is stored, not inferred from the endpoint`() {
        // Inferring it from `apiUrl` is why "tapping Custom does nothing" was true. `Custom` carries an
        // empty URL by design, so choosing it wrote nothing, the endpoint stayed on DeepSeek's, and the
        // next read matched DeepSeek again — the dialog reopened with the old choice selected.
        val config = source("AiConfig")
        assertTrue(
            "the preset id must be persisted",
            config.contains("var presetId: String"),
        )
        assertTrue(
            "applying a preset must record which one was chosen, even with an empty endpoint",
            Regex("""fun applyPreset[\s\S]{0,220}presetId\s*=""").containsMatchIn(config),
        )

        // And the row must be driven by that id, not by the endpoint label.
        val section = sources().entries
            .first { it.key.nameWithoutExtension == "AssistantSettingsSection" }
            .value
        assertTrue(
            "the row must select on the stored preset id",
            section.contains("selectedValue = current.presetId"),
        )
    }

    @Test
    fun `the overflow menu opens no window of its own`() {
        // Two failure modes, both of which crashed on the tap when the menu shipped:
        //
        // 1. an inner `androidx.compose.ui.window.Popup` nested inside the host window; and
        // 2. a `PopupWindow` host at all, because the Compose view inside it resolves a lifecycle owner
        //    and window context it does not inherit, and the theme's `WindowCompat` calls then address
        //    the wrong window.
        //
        // The card is an overlay in the activity's own view tree, the way both side panels already are.
        val menu = source("TerminalMoreMenu")
        assertTrue(
            "TerminalMoreMenu must not create its own Popup",
            !menu.contains("androidx.compose.ui.window.Popup(") &&
                !Regex("""^\s*Popup\(""", RegexOption.MULTILINE).containsMatchIn(menu),
        )
        assertTrue(
            "TerminalMoreMenu must not apply the screen theme; it builds a plain MaterialTheme",
            !menu.contains("TermuxTheme("),
        )

        val activity = source("TermuxActivity")
        assertTrue(
            "the menu must not be hosted in a PopupWindow",
            !activity.contains("PopupWindow("),
        )
        assertTrue(
            "the menu must be added to the activity's own view group as an overlay",
            activity.contains("parent.addView(overlay)"),
        )
    }

    @Test
    fun `the report is opened in the caller's task, not as a document task`() {
        // A document task made entering and leaving the report a cross-task switch, and the frame drawn
        // during that switch belongs to SystemUI's task animation — it takes the *system* theme's
        // background, which is why the transition flashed white under a light system theme and dark
        // under a dark one while every window property on our side stayed identical.
        //
        // `ReportActivity` lives in termux-shared, outside this module's source root, so it is read from
        // the repository rather than through `source()`.
        val reportFile = listOf(
            java.io.File("../termux-shared/src/main/kotlin/com/termux/shared/activities/ReportActivity.kt"),
            java.io.File("termux-shared/src/main/kotlin/com/termux/shared/activities/ReportActivity.kt"),
        ).firstOrNull { it.isFile } ?: error("ReportActivity.kt not found")
        val report = reportFile.readText()

        assertTrue(
            "FLAG_ACTIVITY_NEW_DOCUMENT must not be passed: it makes the report a separate task",
            // The flag's name appears in the comment recording why it is gone; what matters is that no
            // statement sets it.
            !Regex("""^\s*[^/\s].*FLAG_ACTIVITY_NEW_DOCUMENT""", RegexOption.MULTILINE)
                .containsMatchIn(report),
        )
        assertTrue(
            "FLAG_ACTIVITY_NEW_TASK must stay: the crash-report path arrives through a PendingIntent",
            report.contains("FLAG_ACTIVITY_NEW_TASK"),
        )
        assertTrue(
            "FLAG_ACTIVITY_SINGLE_TOP must stay, so a second report replaces the first",
            report.contains("FLAG_ACTIVITY_SINGLE_TOP"),
        )

        val manifest = java.io.File("src/main/AndroidManifest.xml")
            .takeIf { it.isFile }
            ?: java.io.File("../app/src/main/AndroidManifest.xml")
        assertTrue("manifest not found", manifest.isFile)
        val manifestText = manifest.readText()
        assertTrue(
            "documentLaunchMode must be gone from the report's manifest entry",
            // Matched as an attribute, not as a word: the comment above the entry names it while
            // explaining why it is gone.
            !Regex("""android:documentLaunchMode""").containsMatchIn(manifestText),
        )

        // The same-task theme still has to agree with the settings screen: its window background and the
        // disabled transition overlap are what make the in-task switch invisible.
        val themes = listOf(
            java.io.File("src/main/res/values/themes.xml"),
            java.io.File("../app/src/main/res/values/themes.xml"),
        ).firstOrNull { it.isFile }?.readText() ?: error("themes.xml not found")
        val reportStyle = themes.substringAfter("""<style name="Theme.TermuxApp.Report""")
            .substringBefore("</style>")
        assertTrue(
            "the report theme must share the settings screen's window background",
            reportStyle.contains("@color/surface_dark"),
        )
        assertTrue(
            "the report theme must disable enter-transition overlap",
            reportStyle.contains("windowAllowEnterTransitionOverlap\">false"),
        )
        assertTrue(
            "the report theme must disable return-transition overlap",
            reportStyle.contains("windowAllowReturnTransitionOverlap\">false"),
        )
    }

    @Test
    fun `the overflow card is sized by an explicit width, not by its host`() {
        // `fillMaxWidth` in each row takes whatever the parent allows. With no width on the card itself
        // that was the screen, so the card filled it. The card names its width; the rows then fill the
        // card, which is also what keeps the whole row clickable.
        val menu = source("TerminalMoreMenu")
        assertTrue(
            "the card must take an explicit width from the caller",
            menu.contains("width: androidx.compose.ui.unit.Dp") && menu.contains(".width(width)"),
        )
        assertTrue(
            "the width rule must be half a side panel, with a floor for narrow screens",
            menu.contains("SidePanelMetrics.widthPx(") && menu.contains("MIN_WIDTH_DP"),
        )

        val activity = source("TermuxActivity")
        assertTrue(
            "the activity must take the width from that rule, not from a dp constant",
            activity.contains("TerminalMoreMenuMetrics.widthDp("),
        )
    }

    @Test
    fun `the overflow card sits above the quick-input toolbar`() {
        // The card hung off the bottom of the screen, which is where the extra-keys bar is, so it drew
        // over the one control bar that has to stay reachable.
        val activity = source("TermuxActivity")
        assertTrue(
            "the menu host must be anchored above the toolbar",
            activity.contains("RelativeLayout.ABOVE, R.id.terminal_toolbar_view_pager"),
        )
    }

    @Test
    fun `the wake-lock row shows its state in its icon`() {
        // A single icon could not say which way the toggle was pointing, and the parameter carrying the
        // state had been deleted as "unused" — so the row looked identical either way. The state is
        // carried by the glyph alone: filled while held, open outline while not.
        val menu = source("TerminalMoreMenu")
        assertTrue(
            "the row's icon must depend on the wake-lock state",
            menu.contains("if (keepScreenOn) Icons.Filled.Lock else Icons.Outlined.LockOpen"),
        )
        assertTrue(
            "the activity must pass the live state",
            source("TermuxActivity").contains("keepScreenOn = keepScreenOn"),
        )
    }

    @Test
    fun `every choice setting uses the same shape as the language row`() {
        // `SettingsDropdownItem` was an editable-looking bordered field, and it was the only control on
        // any page with a box drawn around it. One shape for every choice is the consistency the report
        // asked for, so the old component must not come back.
        assertTrue(
            "SettingsDropdownItem must not reappear: it is the bordered-field shape that was replaced",
            !sources().any { (file, text) ->
                file.nameWithoutExtension != "SettingsWiringTest" &&
                    Regex("""fun (<[^>]+>\s*)?SettingsDropdownItem\(""").containsMatchIn(text)
            },
        )
        assertTrue(
            "the choice component must exist",
            source("SettingsComponents").contains("fun <T> SettingsChoiceItem("),
        )
    }

    @Test
    fun `the About entry opens the report directly`() {
        // There used to be a `settings_about` destination whose whole content was one more row that
        // opened the report, making About the only main-page entry that cost two taps.
        val screen = source("SettingsScreen")
        assertTrue(
            "the About row must open the report itself",
            screen.contains("openAboutReport(context)"),
        )
        assertTrue(
            "the intermediate About destination must be gone",
            !source("SettingsNavigation").contains("SettingsDestination.About"),
        )
        assertTrue(
            "the report title must come from a resource, not a literal",
            source("AboutReport").contains("R.string.about_preference_title"),
        )
    }
}
