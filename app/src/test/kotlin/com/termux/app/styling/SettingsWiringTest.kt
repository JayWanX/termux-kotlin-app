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
 * switches saved a value nothing looked at. Both are now the same defect class, and this pins the fix from
 * the outside.
 *
 * The scan is textual on purpose. It cannot prove behaviour, only that the wiring exists; "a key with
 * literally zero readers" is exactly what it catches, and that was the whole bug.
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

    private fun store(): String = sources().entries
        .firstOrNull { it.key.nameWithoutExtension == "TerminalSettingsStore" }
        ?.value
        ?: error("TerminalSettingsStore not found")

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
    }

    @Test
    fun `every terminal setting is written where the terminal reads it`() {
        // Each setter must reach TermuxAppSharedPreferences, termux.properties or colors.properties —
        // never only a DataStore.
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
        )
        setters.forEach { (setter, marker) ->
            val scoped = body.substringAfter("fun $setter")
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
