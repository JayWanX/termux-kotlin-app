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
    fun `coming back from a styling screen reloads both halves`() {
        // The reload is split across two clients: the session client owns `checkForFontAndColors` (which
        // reloads `colors.properties` and the font file) and the view client owns the keyboard, cursor and
        // text size. Only the view client was called on return, so a colour scheme or a font chosen on the
        // styling screen did nothing until the session was restarted.
        val onStart = source("TermuxActivity").substringAfter("override fun onStart()")
            .substringBefore("override fun onResume()")
        assertTrue(
            "onStart must reload the session client too, or colours and fonts stay stale",
            onStart.contains("mTermuxTerminalSessionActivityClient?.onReloadActivityStyling()"),
        )
        assertTrue(
            "onStart must reload the view client, or the cursor and text size stay stale",
            onStart.contains("mTermuxTerminalViewClient?.onReloadActivityStyling()"),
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
    fun `the styling screen applies palettes through the settings store`() {
        // It used to call `StylingManager.setColorScheme`, which wrote `colors.properties` and then recorded
        // the name in its own DataStore — two writers, one reader, and the reader was the wrong one.
        val activity = source("StylingActivity")
        assertTrue(
            "StylingActivity must apply a palette through the store",
            activity.contains("settingsStore.setColorScheme("),
        )
        assertTrue(
            "StylingActivity must not keep its own writer",
            !activity.contains("stylingManager.setColorScheme("),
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
}
