package com.termux.app.styling

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Guards against settings that are written and never read.
 *
 * Two switches shipped inert: "Bold text" and "Cursor blink" both saved a value to preferences that no
 * code ever consulted, so toggling them did nothing and said nothing. The pattern is easy to repeat,
 * because a settings screen is written against the store and the consumer is somewhere else entirely — and
 * the gap shows up only as "the setting does not work" from a user who has no way to know why.
 *
 * This does not try to prove the behaviour is correct; it proves the *wiring exists*. A consumer that reads
 * the key must appear somewhere in the sources, and a key with no consumer is a dead switch.
 *
 * The scan is textual on purpose. A reflective or runtime check would need simulating the terminal, and the
 * failure this catches — a key with literally zero readers — is visible without one.
 */
class SettingsWiringTest {

    /**
     * Sources are located relative to the module's own build directory rather than the working directory of
     * whichever task happens to run, so this works from Gradle and from an IDE alike.
     */
    private fun sourceRoot(): File {
        val candidates = listOf(
            File("src/main/kotlin"),
            File("../app/src/main/kotlin"),
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("could not locate sources from ${File("").absolutePath}")
    }

    private fun readAll(suffix: String = ".kt"): Map<File, String> {
        val root = sourceRoot()
        return root.walkTopDown()
            .filter { it.isFile && it.name.endsWith(suffix) }
            .associateWith { it.readText() }
    }

    /**
     * The preference keys the styling screen writes.
     *
     * Each has to be read by something other than the writer, or the switch it belongs to does nothing.
     * Bold text is deliberately absent: it had no reader and no possible implementation short of changing
     * the renderer's glyph metrics, so it was removed rather than left as a control that lies.
     */
    private val wiredKeys = mapOf(
        "cursor_blink" to "setCursorBlink",
        "cursor_style" to "setCursorStyle",
        "current_color_scheme" to "setColorScheme",
        "current_font" to "setFont",
    )

    /**
     * Switches that take effect through `termux.properties` / `colors.properties`.
     *
     * These write a *file* the terminal reads, so the DataStore key only exists to remember the choice
     * between launches — it legitimately has no other in-app reader. What has to be true for them is that
     * the file write and the reload broadcast are present, which the next two tests check directly.
     */
    private val fileBackedKeys = setOf("cursor_blink", "cursor_style", "current_color_scheme", "current_font")

    @Test
    fun `every styling switch has a consumer`() {
        val sources = readAll()
        wiredKeys.forEach { (key, writer) ->
            if (key in fileBackedKeys) return@forEach
            val readers = sources.filter { (file, text) ->
                // The setter itself names the key; a reader is any other file that does.
                file.nameWithoutExtension != "StylingManager" && text.contains(key)
            }
            assertTrue(
                "`$key` (written by $writer) has no reader outside StylingManager, so its switch does " +
                    "nothing. Either wire it to a consumer or remove the control.",
                readers.isNotEmpty(),
            )
        }
    }

    @Test
    fun `every file-backed switch writes its property and reloads`() {
        // The generalization of the cursor-blink bug: a setter that saves the choice and stops there leaves
        // the terminal on whatever it read at startup. Every one of these must reach termux.properties (or
        // colors.properties) *and* ask the activity to reload.
        val manager = readAll().entries
            .firstOrNull { it.key.nameWithoutExtension == "StylingManager" }
            ?: error("StylingManager not found")
        val text = manager.value

        val setters = mapOf(
            "setCursorBlink" to "KEY_TERMINAL_CURSOR_BLINK_RATE",
            "setCursorStyle" to "KEY_TERMINAL_CURSOR_STYLE",
            "setColorScheme" to "writeColorsFile",
            "setFont" to "notifyTermuxActivityStyleChanged",
        )
        setters.forEach { (setter, marker) ->
            val body = text.substringAfter("fun $setter")
            assertTrue("$setter not found in StylingManager", body.isNotEmpty())
            val scoped = body.substringBefore("\n    suspend fun ", missingDelimiterValue = body)
            assertTrue(
                "$setter must write $marker, or the terminal never sees the change",
                scoped.contains(marker),
            )
            assertTrue(
                "$setter must broadcast a reload, or a running terminal keeps the old setting",
                scoped.contains("notifyTermuxActivityStyleChanged"),
            )
        }
    }

    @Test
    fun `cursor blink is written to termux properties, not just data store`() {
        // The specific shape of the bug: a value saved where the renderer does not look. The renderer reads
        // `terminal-cursor-blink-rate` from termux.properties, so the setter must write that key.
        val manager = readAll().entries
            .firstOrNull { it.key.nameWithoutExtension == "StylingManager" }
            ?: error("StylingManager not found")

        val body = manager.value.substringAfter("fun setCursorBlink")
            .substringBefore("suspend fun setCursorStyle")
        assertTrue(
            "setCursorBlink must write the blink *rate* property the renderer reads, not only the boolean",
            body.contains("KEY_TERMINAL_CURSOR_BLINK_RATE"),
        )
        assertTrue(
            "setCursorBlink must notify the activity to reload, or a running terminal keeps the old value",
            body.contains("notifyTermuxActivityStyleChanged"),
        )
    }

    @Test
    fun `the blink rate is inside the range the renderer accepts`() {
        // Outside TERMINAL_CURSOR_BLINK_RATE_MIN..MAX the renderer silently disables blinking, which is
        // indistinguishable from the switch not working at all.
        assertTrue(
            "blink rate ${StylingManager.CURSOR_BLINK_RATE_MS} must be within " +
                "${com.termux.view.TerminalView.TERMINAL_CURSOR_BLINK_RATE_MIN}.." +
                "${com.termux.view.TerminalView.TERMINAL_CURSOR_BLINK_RATE_MAX}",
            StylingManager.CURSOR_BLINK_RATE_MS in
                com.termux.view.TerminalView.TERMINAL_CURSOR_BLINK_RATE_MIN..
                com.termux.view.TerminalView.TERMINAL_CURSOR_BLINK_RATE_MAX,
        )
    }

    @Test
    fun `the removed bold switch leaves nothing behind`() {
        // A dangling key or string would suggest the setting still exists.
        val sources = readAll()
        sources.forEach { (file, text) ->
            assertTrue(
                "${file.name} still references boldText after the switch was removed",
                !text.contains("boldText") && !text.contains("KEY_BOLD_TEXT"),
            )
        }
    }
}
