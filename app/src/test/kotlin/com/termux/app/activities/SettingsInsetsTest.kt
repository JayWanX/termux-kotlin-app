package com.termux.app.activities

import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests that the settings screen clears the status bar by insetting, not by going opaque.
 *
 * The screen is drawn under a translucent status bar, like the terminal screen, and the toolbar's
 * title ran into the clock. The first attempt at a fix made the bar opaque, which hid the overlap only
 * as long as the bar and the toolbar happened to be the same colour, and made this screen's chrome jump
 * relative to the terminal's. The fix that survives a palette change is to pad the content by the
 * height the system actually reports.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SettingsInsetsTest {

    private fun activity(): SettingsActivity =
        Robolectric.buildActivity(SettingsActivity::class.java).setup().get()

    private fun root(activity: SettingsActivity): View {
        val view = activity.findViewById<View>(com.termux.R.id.activity_settings_root)
        assertNotNull("the root needs an id for the inset to be applied to", view)
        return view!!
    }

    @Test
    fun `the root starts with no top padding`() {
        // Guards the test itself: if the layout already had padding, the assertions below would pass
        // without the listener doing anything.
        assertEquals(0, root(activity()).paddingTop)
    }

    @Test
    fun `a status bar inset becomes top padding on the root`() {
        val activity = activity()
        val root = root(activity)
        val statusBarPx = 96

        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), androidx.core.graphics.Insets.of(0, statusBarPx, 0, 0))
            .build()
        ViewCompat.dispatchApplyWindowInsets(root, insets)

        assertEquals("the content must move down by the status bar's height", statusBarPx, root.paddingTop)
    }

    @Test
    fun `the inset is not applied twice`() {
        // The listener runs on every inset change — keyboard open, rotation, a cutout appearing — so
        // it must set the padding from the measured height rather than add to what is already there.
        // Otherwise the content creeps down the screen a status bar at a time.
        val activity = activity()
        val root = root(activity)
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), androidx.core.graphics.Insets.of(0, 96, 0, 0))
            .build()

        ViewCompat.dispatchApplyWindowInsets(root, insets)
        ViewCompat.dispatchApplyWindowInsets(root, insets)
        ViewCompat.dispatchApplyWindowInsets(root, insets)

        assertEquals(96, root.paddingTop)
    }

    @Test
    fun `a taller cutout wins over the status bar`() {
        val activity = activity()
        val root = root(activity)
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), androidx.core.graphics.Insets.of(0, 60, 0, 0))
            .setInsets(WindowInsetsCompat.Type.displayCutout(), androidx.core.graphics.Insets.of(0, 140, 0, 0))
            .build()
        ViewCompat.dispatchApplyWindowInsets(root, insets)
        assertEquals("the cutout is taller and must win", 140, root.paddingTop)
    }

    @Test
    fun `a zero inset leaves the layout alone`() {
        val activity = activity()
        val root = root(activity)
        ViewCompat.dispatchApplyWindowInsets(root, WindowInsetsCompat.CONSUMED)
        assertEquals(0, root.paddingTop)
    }

    @Test
    fun `the settings theme keeps the status bar translucent`() {
        // The regression to guard against: the overlap was "fixed" by making the bar opaque
        // (windowTranslucentStatus=false + an opaque statusBarColor). That makes this screen's chrome
        // jump relative to the terminal's, and it only hides the overlap while the bar and the toolbar
        // happen to resolve to the same colour. Resolved through the real theme, so putting the flag
        // back fails here.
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
}
