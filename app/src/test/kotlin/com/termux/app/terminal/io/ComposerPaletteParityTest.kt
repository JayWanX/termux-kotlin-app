package com.termux.app.terminal.io

import android.content.Context
import androidx.core.content.ContextCompat
import com.termux.R
import com.termux.app.terminal.ComposerTint
import com.termux.shared.theme.TermuxUiColorScheme
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pins that the toolbar composer and the assistant composer use the same palette.
 *
 * The two are the same control on the same screen, but one is painted from Kotlin
 * ([TermuxUiColorScheme], through Compose) and the other from XML colour resources resolved by
 * [ToolbarComposerStyle]. Nothing in the build connects them, so without this a palette change to one
 * would silently leave the other behind — which is exactly how they drifted apart before.
 *
 * The expected values are now taken from [ComposerTint], which is the single place both sides derive
 * from, so these assertions check the resources rather than restating a colour literal a third time.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ComposerPaletteParityTest {

    private val context: Context
        get() = Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity::class.java)
            .setup().get()

    private fun color(id: Int): Int = ContextCompat.getColor(context, id)

    @Test
    fun `the dark composer fill is the palette's surfaceVariant`() {
        assertEquals(ComposerTint.fill(TermuxUiColorScheme.DARK), color(R.color.composer_surface_dark))
    }

    @Test
    fun `the light composer fill is the palette's surfaceVariant`() {
        assertEquals(ComposerTint.fill(TermuxUiColorScheme.LIGHT), color(R.color.composer_surface_light))
    }

    @Test
    fun `composer text follows onSurface in both variants`() {
        assertEquals(ComposerTint.text(TermuxUiColorScheme.DARK), color(R.color.composer_text_dark))
        assertEquals(ComposerTint.text(TermuxUiColorScheme.LIGHT), color(R.color.composer_text_light))
    }

    @Test
    fun `composer hints follow onSurfaceVariant in both variants`() {
        assertEquals(ComposerTint.hint(TermuxUiColorScheme.DARK), color(R.color.composer_hint_dark))
        assertEquals(ComposerTint.hint(TermuxUiColorScheme.LIGHT), color(R.color.composer_hint_light))
    }

    @Test
    fun `the send button uses the accent, with the palette's onPrimary for the glyph`() {
        assertEquals(ComposerTint.sendFill(TermuxUiColorScheme.DARK), color(R.color.composer_accent_dark))
        assertEquals(ComposerTint.sendGlyph(TermuxUiColorScheme.DARK), color(R.color.composer_on_accent_dark))
        assertEquals(ComposerTint.sendFill(TermuxUiColorScheme.LIGHT), color(R.color.composer_accent_light))
        assertEquals(ComposerTint.sendGlyph(TermuxUiColorScheme.LIGHT), color(R.color.composer_on_accent_light))
    }

    @Test
    fun `the disabled send button follows ComposerTint too`() {
        // Exact, not approximate: the whole point of ComposerTint is that the Compose side and the XML
        // side cannot diverge, and a "close enough" assertion would let them.
        assertEquals(
            ComposerTint.sendFillDisabled(TermuxUiColorScheme.DARK),
            color(R.color.composer_send_disabled_dark),
        )
        assertEquals(
            ComposerTint.sendFillDisabled(TermuxUiColorScheme.LIGHT),
            color(R.color.composer_send_disabled_light),
        )
        assertEquals(
            ComposerTint.sendGlyphDisabled(TermuxUiColorScheme.DARK),
            color(R.color.composer_on_send_disabled_dark),
        )
        assertEquals(
            ComposerTint.sendGlyphDisabled(TermuxUiColorScheme.LIGHT),
            color(R.color.composer_on_send_disabled_light),
        )
    }

    @Test
    fun `the disabled fill is not the accent`() {
        listOf(TermuxUiColorScheme.DARK to R.color.composer_accent_dark, TermuxUiColorScheme.LIGHT to R.color.composer_accent_light)
            .forEach { (palette, accentRes) ->
                val disabled = ComposerTint.sendFillDisabled(palette)
                val accent = color(accentRes)
                org.junit.Assert.assertNotEquals(disabled, accent)
                org.junit.Assert.assertNotEquals(disabled and 0x00FFFFFF, accent and 0x00FFFFFF)
            }
    }

    @Test
    fun `the border is lifted off the fill enough to be visible`() {
        // The assistant's field had this same defect: a border at `outline` strength sat within a
        // couple of percent of the fill and read as no border at all. Asserted as a minimum distance
        // per channel rather than an exact blend, so the value can be retuned without breaking the
        // guarantee that matters.
        assertVisiblyDifferent(
            fill = color(R.color.composer_surface_dark),
            stroke = color(R.color.composer_stroke_dark),
            label = "dark",
        )
        assertVisiblyDifferent(
            fill = color(R.color.composer_surface_light),
            stroke = color(R.color.composer_stroke_light),
            label = "light",
        )
    }

    @Test
    fun `the stroke resource is exactly what ComposerTint produces`() {
        assertEquals(ComposerTint.stroke(TermuxUiColorScheme.DARK), color(R.color.composer_stroke_dark))
        assertEquals(ComposerTint.stroke(TermuxUiColorScheme.LIGHT), color(R.color.composer_stroke_light))
    }

    @Test
    fun `the cursor uses the accent`() {
        assertEquals(ComposerTint.cursor(TermuxUiColorScheme.DARK), color(R.color.composer_accent_dark))
        assertEquals(ComposerTint.cursor(TermuxUiColorScheme.LIGHT), color(R.color.composer_accent_light))
    }

    private fun assertVisiblyDifferent(fill: Int, stroke: Int, label: String) {
        fun channel(argb: Int, shift: Int) = (argb shr shift) and 0xFF
        val deltas = listOf(16, 8, 0).map { kotlin.math.abs(channel(fill, it) - channel(stroke, it)) }
        assertEquals(
            "$label border differs from its fill by $deltas; it must be visible",
            true,
            deltas.any { it >= 24 },
        )
    }

    @Test
    fun `the activity themes define every composer attribute`() {
        // The layout pins text colour through `?attr/…`, and ToolbarComposerStyle reads the rest from
        // the theme. An attribute missing from a variant would resolve to the fallback, i.e. the dark
        // palette on a light terminal — wrong but silent.
        //
        // Resolved against the real activity theme rather than a bare Context: a manually constructed
        // Activity has no base context, so obtainStyledAttributes would throw instead of reporting.
        val activity = context as androidx.appcompat.app.AppCompatActivity
        listOf(
            R.style.Theme_TermuxActivity,
            R.style.Theme_TermuxActivity_Light,
        ).forEach { theme ->
            activity.setTheme(theme)
            listOf(
                R.attr.toolbarInputBackgroundColor,
                R.attr.toolbarInputStrokeColor,
                R.attr.toolbarInputTextColor,
                R.attr.toolbarInputHintColor,
                R.attr.toolbarInputCursorColor,
                R.attr.toolbarSendBackgroundColor,
                R.attr.toolbarSendIconColor,
                R.attr.toolbarSendDisabledBackgroundColor,
                R.attr.toolbarSendDisabledIconColor,
            ).forEach { attr ->
                val typed = activity.theme.obtainStyledAttributes(intArrayOf(attr))
                val resolved = try {
                    typed.getColor(0, 0)
                } finally {
                    typed.recycle()
                }
                assertEquals(
                    "theme $theme is missing attribute $attr",
                    true,
                    resolved != 0,
                )
            }
        }
    }
}
