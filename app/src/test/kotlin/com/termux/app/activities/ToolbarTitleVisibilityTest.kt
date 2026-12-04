package com.termux.app.activities

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import androidx.appcompat.widget.Toolbar
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The toolbar title must be visible in both palettes.
 *
 * It was not, in the light one, and no assertion on a colour constant would have caught it. The toolbar's
 * background comes from `?attr/colorPrimaryDark`, while its title, its menu text and its up arrow come from
 * `?attr/actionBarTheme` — two independent attributes. This app's light theme sets the background to
 * `appbar_light`, which is pure white, and left `actionBarTheme` at Material's
 * `ThemeOverlay.MaterialComponents.Dark.ActionBar`, whose `textColorPrimary` is also pure white. The
 * settings screen therefore rendered a white title on a white bar and showed an empty strip with the back
 * arrow gone too.
 *
 * So this test draws the real toolbar with the real themes and measures the ink, rather than checking that
 * some colour is "light" or "dark". Pixels are the only thing that distinguishes "the same colour" from
 * "two colours that were each individually fine".
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class ToolbarTitleVisibilityTest {

    private companion object {
        const val WIDTH = 600
        const val HEIGHT = 200

        /** Title text has to produce at least this much luminance spread to count as drawn. */
        const val MIN_INK_RANGE = 0.15
    }

    private fun luminance(c: Int): Double {
        fun channel(value: Int): Double {
            val v = (value and 0xFF) / 255.0
            return if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channel(c shr 16) + 0.7152 * channel(c shr 8) + 0.0722 * channel(c)
    }

    /** Draws the shared toolbar partial under [themeRes] and reports its luminance spread. */
    private fun inkRange(themeRes: Int): Double {
        val activity = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val themed: Context = ContextThemeWrapper(activity, themeRes)

        val container = LayoutInflater.from(themed)
            .inflate(com.termux.shared.R.layout.partial_primary_toolbar, null)
        val toolbar = container.findViewById<Toolbar>(com.termux.shared.R.id.toolbar)
        toolbar.title = "Termux Settings"

        container.measure(
            View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY),
        )
        container.layout(0, 0, WIDTH, HEIGHT)

        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        container.draw(Canvas(bitmap))

        var min = Double.MAX_VALUE
        var max = -1.0
        for (y in 0 until toolbar.height) {
            for (x in 0 until WIDTH) {
                val l = luminance(bitmap.getPixel(x, y))
                if (l < min) min = l
                if (l > max) max = l
            }
        }
        return max - min
    }

    @Test
    fun `the title is drawn in the dark theme`() {
        val range = inkRange(com.termux.R.style.Theme_TermuxApp_Settings)
        assertTrue(
            "the dark theme must draw a title: luminance spread $range is below $MIN_INK_RANGE",
            range >= MIN_INK_RANGE,
        )
    }

    @Test
    fun `the title is drawn in the light theme`() {
        // The regression. Before `ThemeOverlay.TermuxApp.ActionBar.Light` this measured exactly 0.0 — a
        // white title on a white bar, with nothing to see and nothing to fail.
        val range = inkRange(com.termux.R.style.Theme_TermuxApp_Settings_Light)
        assertTrue(
            "the light theme must draw a title: luminance spread $range is below $MIN_INK_RANGE",
            range >= MIN_INK_RANGE,
        )
    }

    @Test
    fun `the light theme's bar is not painted in the dark palette's colour`() {
        // The other half of the same report: a light settings page with a dark strip behind the status bar.
        val activity = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val light: Context = ContextThemeWrapper(activity, com.termux.R.style.Theme_TermuxApp_Settings_Light)
        val dark: Context = ContextThemeWrapper(activity, com.termux.R.style.Theme_TermuxApp_Settings)

        fun windowBackground(ctx: Context): Int {
            val v = android.util.TypedValue()
            ctx.theme.resolveAttribute(android.R.attr.windowBackground, v, true)
            return if (v.type in android.util.TypedValue.TYPE_FIRST_COLOR_INT..
                android.util.TypedValue.TYPE_LAST_COLOR_INT
            ) {
                v.data
            } else {
                @Suppress("DEPRECATION")
                ctx.resources.getColor(v.resourceId)
            }
        }

        val lightBackground = windowBackground(light)
        val darkBackground = windowBackground(dark)

        assertTrue(
            "the light theme's window background must be light: #%08X".format(lightBackground),
            luminance(lightBackground) > 0.5,
        )
        assertFalse(
            "the light and dark themes must not paint the same window background",
            lightBackground == darkBackground,
        )
    }
}
