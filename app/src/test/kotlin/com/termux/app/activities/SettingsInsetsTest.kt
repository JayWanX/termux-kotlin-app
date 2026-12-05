package com.termux.app.activities

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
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
 * The old settings Activity inset the status bar by padding a known root view. The Compose settings
 * activity handles the same problem differently: it keeps the status bar translucent and paints the
 * window background from the applied palette, so the strip behind the bar follows the theme without
 * rebuilding the activity. These tests guard that contract — the bar must stay translucent, and the
 * window background must be a solid colour derived from the palette rather than left transparent.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SettingsInsetsTest {

    private fun activity() =
        Robolectric.buildActivity(com.termux.app.ui.settings.ComposeSettingsActivity::class.java)
            .setup().get()

    @Test
    fun `the settings theme keeps the status bar translucent`() {
        // The regression to guard against: the overlap was "fixed" by making the bar opaque
        // (windowTranslucentStatus=false + an opaque statusBarColor). That makes this screen's chrome
        // jump relative to the terminal's, and it only hides the overlap while the bar and the toolbar
        // happen to resolve to the same colour.
        val activity = activity()
        val types = activity.theme.obtainStyledAttributes(
            intArrayOf(android.R.attr.windowTranslucentStatus, android.R.attr.windowLightStatusBar),
        )
        val translucent = try {
            types.getBoolean(0, false)
        } finally {
            types.recycle()
        }
        assertTrue("the status bar must stay translucent; the inset handles the overlap", translucent)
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
