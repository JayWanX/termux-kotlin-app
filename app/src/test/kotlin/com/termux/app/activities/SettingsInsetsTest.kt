package com.termux.app.activities

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests for the settings window's status-bar treatment.
 *
 * The strip behind the status bar must be the palette's own colour. The first attempt at this kept the
 * bar *translucent* and painted the window background, on the theory that the background would show
 * through. It cannot: `windowTranslucentStatus` makes the framework draw a black scrim over that band,
 * on top of whatever the app paints, and `statusBarColor` is ignored while it is set. So a light palette
 * produced a grey strip over a pale page no matter what the window background was, which is why the
 * report survived three "fixes".
 *
 * The contract is therefore: transparent bar (not translucent), drawn system bar backgrounds on, and a
 * solid window background behind it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SettingsInsetsTest {

    private fun activity() =
        Robolectric.buildActivity(com.termux.app.ui.settings.ComposeSettingsActivity::class.java)
            .setup().get()

    @Test
    fun `the settings theme uses a transparent status bar, not a translucent one`() {
        // Translucent is the defect, not the fix: it adds a framework scrim over the band.
        val activity = activity()
        val types = activity.theme.obtainStyledAttributes(
            intArrayOf(
                android.R.attr.windowTranslucentStatus,
                android.R.attr.statusBarColor,
                android.R.attr.windowDrawsSystemBarBackgrounds,
            ),
        )
        val translucent = types.getBoolean(0, false)
        val statusBarColor = types.getInt(1, Color.BLACK)
        val drawsSystemBarBackgrounds = types.getBoolean(2, false)
        types.recycle()

        assertFalse(
            "windowTranslucentStatus must be off; it makes the framework tint the band",
            translucent,
        )
        assertEquals(
            "the status bar must be transparent so the window background shows through",
            Color.TRANSPARENT,
            statusBarColor,
        )
        assertTrue(
            "windowDrawsSystemBarBackgrounds must be on, or the transparent bar is not drawn at all",
            drawsSystemBarBackgrounds,
        )
    }

    @Test
    fun `the settings window has a solid background`() {
        // The status bar is translucent, so what shows behind it is the window background. A null or
        // transparent background leaves a light strip above a dark page (or vice versa) after a palette
        // change. The activity sets a ColorDrawable from the palette on every composition.
        val activity = activity()
        val background = activity.window.decorView.background
        assertNotNull("the window needs a solid background behind the translucent bar", background)
        assertTrue(
            "the background must be a solid colour, not a transparent placeholder",
            background is ColorDrawable && background.color != Color.TRANSPARENT,
        )
    }
}
