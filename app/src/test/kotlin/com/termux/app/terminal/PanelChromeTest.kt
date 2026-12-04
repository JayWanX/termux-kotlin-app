package com.termux.app.terminal

import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.termux.shared.theme.TermuxUiColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Pins that both side panels' headers are the same shape.
 *
 * The two panels are open together often enough that their headers are compared directly, and every
 * complaint about the pair has been about a difference the compiler cannot see: a title at 16sp on one
 * side and 14sp on the other, one close button 34dp with a 22dp glyph against 30dp with a 17dp glyph,
 * and a divider under only one of them. None of that would fail any other test.
 *
 * The metrics themselves live in [PanelChrome], which the Compose side reads too; this asserts that the
 * view-based side actually uses them rather than its own copies of the numbers.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class PanelChromeTest {

    private fun activity(): AppCompatActivity =
        Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()

    private fun panel(palette: TermuxUiColorScheme.Scheme = TermuxUiColorScheme.DARK): SessionListPanelView =
        SessionListPanelView(activity(), PanelSide.LEFT, palette).apply {
            submit(listOf(SessionRow("a", 1, "main", "idle", null, null, true, false, false)))
            setTitle("Sessions  ·  1")
            measure(
                View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY),
            )
            layout(0, 0, 720, 1280)
        }

    private fun collect(view: View): List<View> = buildList {
        add(view)
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) addAll(collect(view.getChildAt(i)))
        }
    }

    private fun density(panel: View) = panel.resources.displayMetrics.density

    @Test
    fun `the header is the shared fixed height`() {
        val panel = panel()
        val header = panel.getChildAt(0)
        val expected = (PanelChrome.HEADER_HEIGHT_DP * density(panel)).toInt()
        // Within a pixel of the dp value, so a rounding difference does not fail the test but a
        // different height does.
        assertTrue(
            "header was ${header.height}px, expected about ${expected}px",
            kotlin.math.abs(header.height - expected) <= 1,
        )
    }

    @Test
    fun `a divider sits directly under the header`() {
        val panel = panel()
        // Header, divider, scroll, footer. The divider is the second child, which is what makes it
        // impossible to forget: it is part of the fixed child order rather than something a subclass
        // adds.
        assertTrue("the panel must have at least four children", panel.childCount >= 4)
        val divider = panel.getChildAt(1)
        val expected = (PanelChrome.DIVIDER_HEIGHT_DP * density(panel)).toInt().coerceAtLeast(1)
        assertTrue("divider height was ${divider.height}", divider.height == expected)
    }

    @Test
    fun `the divider is painted in the palette's outline colour`() {
        val panel = panel()
        val divider = panel.getChildAt(1)
        val drawable = divider.background as? android.graphics.drawable.ColorDrawable
        assertNotNull("the divider must be painted", drawable)
        assertEquals(TermuxUiColorScheme.DARK.outline, drawable!!.color)
    }

    @Test
    fun `the title uses the shared size`() {
        val panel = panel()
        val header = panel.getChildAt(0) as LinearLayout
        val title = header.getChildAt(0) as TextView
        assertEquals(PanelChrome.TITLE_SIZE_SP, title.textSize / panel.resources.displayMetrics.scaledDensity, 0.6f)
    }

    @Test
    fun `the header controls match the shared touch target`() {
        val panel = panel()
        val header = panel.getChildAt(0) as LinearLayout
        val expected = (PanelChrome.CLOSE_BUTTON_DP * density(panel)).toInt()

        // The settings control is at index 1 and the collapse arrow at index 2; the title is at 0. Both
        // controls are the same size on purpose — they sit next to each other in one row, and a pair of
        // different sizes reads as two controls from different screens.
        val settings = header.getChildAt(1) as ImageButton
        val collapse = header.getChildAt(2) as ImageButton

        assertEquals("Settings", settings.contentDescription)
        assertEquals("Collapse panel", collapse.contentDescription)

        listOf(settings to "settings", collapse to "collapse").forEach { (button, label) ->
            assertTrue(
                "$label button was ${button.layoutParams.width}px, expected ${expected}px",
                kotlin.math.abs(button.layoutParams.width - expected) <= 1,
            )
        }
    }

    @Test
    fun `the footer control is the same height as a composer field`() {
        val panel = panel()
        val footer = panel.getChildAt(panel.childCount - 1) as LinearLayout
        val button = footer.getChildAt(0) as LinearLayout
        // Reading the shared constant is the point: the footer's button and the two text fields are
        // stacked in the same corner of the screen and must be the same height.
        assertEquals(
            (ComposerSpec.FIELD_MIN_HEIGHT_DP * density(panel)).toInt(),
            button.minimumHeight,
        )
    }

    @Test
    fun `the composer metrics describe the shape both fields are drawn with`() {
        // Guards the constants themselves against a careless edit: a radius larger than half the height
        // would produce a squircle, and a field shorter than its own padding has no text area.
        assertTrue(ComposerSpec.CORNER_RADIUS_DP <= ComposerSpec.FIELD_MIN_HEIGHT_DP / 2f)
        assertTrue(
            "vertical padding must fit inside the minimum height",
            ComposerSpec.PADDING_VERTICAL_DP * 2 < ComposerSpec.FIELD_MIN_HEIGHT_DP,
        )
        assertTrue(ComposerSpec.SEND_SIZE_DP >= ComposerSpec.SEND_GLYPH_DP)
        assertTrue(ComposerSpec.FIELD_MAX_HEIGHT_DP > ComposerSpec.FIELD_MIN_HEIGHT_DP)
        // The header's close button and the composer's send button are both circular icon targets in
        // the same corner of the same screen; they do not have to be equal, but the send button must
        // never be smaller than the smallest hit target either panel offers.
        assertTrue(ComposerSpec.SEND_SIZE_DP >= PanelChrome.CLOSE_BUTTON_DP)
    }
}
