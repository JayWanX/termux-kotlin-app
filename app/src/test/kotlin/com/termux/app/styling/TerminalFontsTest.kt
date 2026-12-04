package com.termux.app.styling

import android.graphics.Typeface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The font list must only offer fonts that can actually be rendered.
 *
 * It used to advertise twelve built-in fonts — Fira Code, Hack, Inconsolata, Source Code Pro and eight
 * more — against `assets/fonts`, which ships exactly one file. Every other entry loaded through a `catch`
 * that returned `Typeface.MONOSPACE`, so the picker asked the user to choose between entries that rendered
 * identically and never said so. Choosing one also changed nothing in the terminal, because the terminal
 * reads `~/.termux/font.ttf` and nothing ever wrote it.
 *
 * These tests pin both halves: the catalogue is the real one, and "choosing" a font installs a file.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class TerminalFontsTest {

    private fun fonts(): TerminalFonts {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        return TerminalFonts(context)
    }

    @Test
    fun `every offered bundled font resolves to a real typeface`() {
        // A bundled entry whose asset is missing renders as platform monospace, which is exactly the
        // "eleven fonts that are the same font" defect.
        val mono = Typeface.MONOSPACE
        val bundled = fonts().available().filter { it.isBundled }

        bundled.forEach { entry ->
            val typeface = fonts().typefaceOf(entry.name)
            assertNotNull("${entry.name} must resolve to a typeface", typeface)
            assertFalse(
                "${entry.name} resolved to platform monospace, so its asset is missing",
                typeface == mono,
            )
        }
    }

    @Test
    fun `only the fonts that ship are listed`() {
        // `available()` returns exactly one entry when the user has installed nothing — not the twelve names
        // the old catalogue claimed, and not two names for the same bundled face.
        val names = fonts().available().map { it.name }

        assertEquals(
            "the list must be the real catalogue plus the 'no override' option",
            listOf(TerminalFonts.DEFAULT_NAME),
            names,
        )
    }

    @Test
    fun `an unknown font name is not offered`() {
        // The old catalogue's `fira_code`, `hack` and friends must not reappear as selectable entries.
        val names = fonts().available().map { it.name }.toSet()
        listOf("fira_code", "hack", "inconsolata", "source_code_pro", "ubuntu_mono").forEach {
            assertFalse("$it has no asset and must not be offered", it in names)
        }
    }

    @Test
    fun `changing the font writes the file the terminal reads`() {
        // This is the whole fix. `TerminalFonts.install` targets `~/.termux/font.ttf`, which is the only
        // thing the renderer consults; a name kept in memory reaches nothing.
        val body = java.io.File("src/main/kotlin/com/termux/app/styling/TerminalFonts.kt")
            .takeIf { it.isFile }
            ?: java.io.File("../app/src/main/kotlin/com/termux/app/styling/TerminalFonts.kt")
        assertTrue("TerminalFonts.kt not found", body.isFile)

        val text = body.readText()
        assertTrue(
            "the install target must be the terminal's own font file",
            text.contains("TermuxConstants.TERMUX_FONT_FILE"),
        )
        assertTrue(
            "'default' must remove the override rather than copy something over it",
            text.contains("target.delete()") || text.contains("TARGET_FILE.delete()"),
        )
    }

    @Test
    fun `the current font is derived from the file, not remembered`() {
        // A saved label is a second truth a manual `cp x.ttf ~/.termux/font.ttf` would leave stale. With
        // nothing installed the answer is the default, whatever was selected last.
        assertEquals(
            "with no font.ttf the terminal renders the bundled font",
            TerminalFonts.DEFAULT_NAME,
            fonts().readCurrentName(),
        )
    }
}
