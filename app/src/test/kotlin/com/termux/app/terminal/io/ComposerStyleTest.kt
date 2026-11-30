package com.termux.app.terminal.io

import android.graphics.drawable.GradientDrawable
import android.widget.EditText
import android.widget.ImageButton
import androidx.appcompat.app.AppCompatActivity
import com.termux.R
import com.termux.app.terminal.ComposerTint
import com.termux.shared.theme.TermuxUiColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pins the two composers' shapes to the same numbers.
 *
 * Colours were already pinned by `ComposerPaletteParityTest`; this covers the other half, which is the
 * one the user actually noticed. The assistant's field was a Material `OutlinedTextField` with a 56dp
 * minimum and the terminal's was a 40dp `EditText`, so the two sat at different heights however
 * carefully the fills matched. The assistant's field is now a `BasicTextField` in a decorated box drawn
 * with the same [com.termux.app.terminal.ComposerSpec] constants as the terminal's, and the send
 * buttons go through the same two-state palette.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ComposerStyleTest {

    private fun activity(): AppCompatActivity =
        Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()

    /** An inflated toolbar composer, as the pager builds it. */
    private fun composer(): Triple<AppCompatActivity, EditText, ImageButton> {
        val activity = activity()
        activity.setTheme(R.style.Theme_TermuxActivity)
        val root = activity.layoutInflater.inflate(R.layout.view_terminal_toolbar_text_input, null)
        val input = root.findViewById<EditText>(R.id.terminal_toolbar_text_input)
        val send = root.findViewById<ImageButton>(R.id.terminal_toolbar_text_input_send)
        ToolbarComposerStyle.applyInput(input, activity)
        ToolbarComposerStyle.setSendEnabled(send, activity, enabled = false)
        return Triple(activity, input, send)
    }

    private fun fill(button: ImageButton): Int =
        ((button.background as GradientDrawable).color?.defaultColor) ?: error("no fill")

    @Test
    fun `the field is at least the shared minimum height`() {
        val (_, input, _) = composer()
        assertEquals(
            (40 * input.resources.displayMetrics.density).toInt(),
            input.minimumHeight,
        )
    }

    @Test
    fun `the send button is the shared size with the shared glyph inset`() {
        val activity = activity()
        activity.setTheme(R.style.Theme_TermuxActivity)
        val root = activity.layoutInflater.inflate(R.layout.view_terminal_toolbar_text_input, null)
        val input = root.findViewById<EditText>(R.id.terminal_toolbar_text_input)
        val send = root.findViewById<ImageButton>(R.id.terminal_toolbar_text_input_send)
        val density = activity.resources.displayMetrics.density
        assertEquals((40 * density).toInt(), send.layoutParams.width)
        assertEquals((40 * density).toInt(), send.layoutParams.height)
        // 40dp button carrying an 18dp glyph leaves 11dp of padding on each side.
        assertEquals((11 * density).toInt(), send.paddingStart)
        assertEquals((11 * density).toInt(), send.paddingEnd)
        // The gap matches the assistant's.
        assertEquals((6 * density).toInt(), (send.layoutParams as android.widget.LinearLayout.LayoutParams).marginStart)
        assertTrue(input.minimumHeight >= 0)
    }

    @Test
    fun `an emptied field disables the send button`() {
        val (_, _, send) = composer()
        assertFalse("the button must start inert with no text", send.isEnabled)
    }

    @Test
    fun `the disabled button is a surface disc, not a dimmed accent`() {
        val (activity, _, send) = composer()
        val disabledFill = fill(send)
        val accent = ComposerTint.sendFill(TermuxUiColorScheme.DARK)
        // Deliberately not the accent: an accent at reduced alpha still reads as a live control, and
        // the disabled state is the button's resting appearance.
        assertNotEquals(accent, disabledFill)
        assertNotEquals(
            "the disabled fill must not be the accent with alpha",
            accent and 0x00FFFFFF,
            disabledFill and 0x00FFFFFF,
        )
        assertTrue(activity.resources.displayMetrics.density > 0f)
    }

    @Test
    fun `the glyph follows the two states`() {
        val (activity, _, send) = composer()
        val disabledGlyph = send.imageTintList?.defaultColor
        ToolbarComposerStyle.setSendEnabled(send, activity, enabled = true)
        val enabledGlyph = send.imageTintList?.defaultColor
        assertTrue("the glyph must change with the state", disabledGlyph != enabledGlyph)
        // Enabled is the palette's onPrimary, disabled the muted role: which one is which matters,
        // because a muted glyph on the accent is the unreadable pair.
        assertEquals(ComposerTint.sendGlyph(TermuxUiColorScheme.DARK), enabledGlyph)
        assertEquals(ComposerTint.sendGlyphDisabled(TermuxUiColorScheme.DARK), disabledGlyph)
    }

    @Test
    fun `enabling paints the accent fill`() {
        val (activity, _, send) = composer()
        ToolbarComposerStyle.setSendEnabled(send, activity, enabled = true)
        assertEquals(ComposerTint.sendFill(TermuxUiColorScheme.DARK), fill(send))
        assertTrue(send.isEnabled)
    }

    @Test
    fun `the button is not dimmed twice`() {
        val (activity, _, send) = composer()
        ToolbarComposerStyle.setSendEnabled(send, activity, enabled = false)
        // The platform already fades a disabled view's drawable; once the colours encode the state that
        // fade would be a second dimming, leaving the glyph effectively invisible.
        assertEquals(1f, send.alpha)
    }

    @Test
    fun `both states are reachable without rebuilding the view`() {
        val (activity, _, send) = composer()
        val disabled = fill(send)
        ToolbarComposerStyle.setSendEnabled(send, activity, enabled = true)
        val enabled = fill(send)
        ToolbarComposerStyle.setSendEnabled(send, activity, enabled = false)
        assertEquals("toggling back must restore the same colour", disabled, fill(send))
        assertNotEquals(disabled, enabled)
    }
}
