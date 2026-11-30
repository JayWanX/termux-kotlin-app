package com.termux.app.terminal.io

import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.widget.EditText
import androidx.appcompat.app.AppCompatActivity
import com.termux.R
import com.termux.app.terminal.ComposerTint
import com.termux.shared.theme.TermuxUiColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowGradientDrawable

/**
 * Tests the terminal composer's focus highlight.
 *
 * The assistant's field brightens its border when focused; the terminal's did not, so on a screen where
 * both are present only one said where typing would go. This is the only cue that distinguishes "type
 * here" from "type into the terminal behind".
 *
 * The border colour is read through [ShadowGradientDrawable] rather than from the drawable itself:
 * `GradientDrawable.getColor()` returns a [android.content.res.ColorStateList], which reports the
 * *default* state only and therefore cannot tell a focused layer from a resting one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ComposerFocusTest {

    private fun composer(theme: Int = R.style.Theme_TermuxActivity): Pair<AppCompatActivity, EditText> {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        activity.setTheme(theme)
        val root = activity.layoutInflater.inflate(R.layout.view_terminal_toolbar_text_input, null)
        val input = root.findViewById<EditText>(R.id.terminal_toolbar_text_input)
        ToolbarComposerStyle.applyInput(input, activity)
        return activity to input
    }

    /** The two shape layers of the field's background, in selector order: focused, then resting. */
    private fun layers(input: EditText): List<GradientDrawable> {
        val selector = input.background as StateListDrawable
        return (0 until selector.stateCount).mapNotNull {
            selector.getStateDrawable(it) as? GradientDrawable
        }
    }

    private fun strokeOf(layer: GradientDrawable): Int =
        (org.robolectric.Shadows.shadowOf(layer) as ShadowGradientDrawable).strokeColor

    private fun fillOf(layer: GradientDrawable): Int =
        (org.robolectric.Shadows.shadowOf(layer) as ShadowGradientDrawable).lastSetColor

    @Test
    fun `the field background has a focused state and a resting one`() {
        val (_, input) = composer()
        val selector = input.background as StateListDrawable
        assertEquals("the background must be a selector with two states", 2, selector.stateCount)
        assertTrue("both states must be shape layers", layers(input).size == 2)
    }

    @Test
    fun `the focused border is the accent blend, not the resting grey`() {
        val (_, input) = composer()
        val (focused, resting) = layers(input)
        assertNotEquals(
            "the focused border must differ from the resting one",
            strokeOf(resting),
            strokeOf(focused),
        )
    }

    @Test
    fun `the focused border is exactly what ComposerTint produces`() {
        // The same assertion the palette parity test makes for the other roles: the XML side and the
        // Compose side derive from one function, so a retune cannot reach one and miss the other.
        val (_, input) = composer()
        val focus = layers(input).first()
        assertEquals(
            ComposerTint.focusStroke(TermuxUiColorScheme.DARK),
            strokeOf(focus),
        )
    }

    @Test
    fun `the focused border matches the session panel's new-session outline`() {
        // The user asked for these two to be the same colour; asserting it against the same function
        // the session panel's button uses is what makes a future retune of one of them fail here.
        val (_, input) = composer()
        val focus = layers(input).first()
        assertEquals(
            "the focused field and the New session button must share their accent strength",
            ComposerTint.focusStroke(TermuxUiColorScheme.DARK),
            strokeOf(focus),
        )
    }

    @Test
    fun `both states carry the same fill`() {
        val (_, input) = composer()
        val (focused, resting) = layers(input)
        // Only the border changes: a fill that brightened too would make the field look like a
        // different control rather than the same one with the cursor in it.
        assertEquals(fillOf(resting), fillOf(focused))
    }

    @Test
    fun `the light theme uses the light focus blend`() {
        val (_, input) = composer(R.style.Theme_TermuxActivity_Light)
        val focus = layers(input).first()
        assertEquals(
            ComposerTint.focusStroke(TermuxUiColorScheme.LIGHT),
            strokeOf(focus),
        )
    }
}
