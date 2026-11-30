package com.termux.app.terminal.io

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.widget.EditText
import android.widget.ImageButton
import androidx.core.content.ContextCompat
import com.termux.R
import com.termux.app.terminal.ComposerSpec
import com.termux.app.terminal.ComposerTint

/**
 * Paints the terminal toolbar's composer to match the assistant's, and toggles its send button.
 *
 * The two composers are the same control on the same screen — one writes a command to the shell, the
 * other a question to the model — so they share a shape, a fill, a border and a send button. Before
 * this, the toolbar's field was white at 8% alpha with a 15% border while the assistant's was the
 * palette's surfaceVariant with a 35% border, so they looked like two different apps.
 *
 * The colours are resolved at bind time rather than baked into the shape drawables: a `shape` cannot
 * reference theme attributes, and the fill has to follow the terminal's light/dark state, which only
 * the activity theme knows.
 *
 * The disabled appearance matters as much as the enabled one. The assistant's send button has always
 * been disabled until there is something to send; the terminal's was permanently enabled, so it looked
 * live while the field was empty and answered a press with a "Nothing to send" toast. Now both go
 * through [setSendEnabled], which is the only thing that paints the button.
 */
object ToolbarComposerStyle {

    /** Applies the container fill, border, text and hint colours to [editText]. */
    fun applyInput(editText: EditText, context: Context) {
        val fill = attrColor(context, R.attr.toolbarInputBackgroundColor, R.color.composer_surface_dark)
        val stroke = attrColor(context, R.attr.toolbarInputStrokeColor, R.color.composer_stroke_dark)
        // The focused border, from the same pre-composited pair the assistant's field blends on the
        // fly: `focusStroke` mixes the accent over the fill, which is what an alpha stroke would do
        // anyway, so the two composers cannot disagree about how strong "focused" looks.
        val focusStroke = attrColor(
            context,
            R.attr.toolbarInputFocusStrokeColor,
            R.color.composer_stroke_focus_dark,
        )

        (editText.background as? StateListDrawable)?.let { selector ->
            // Two shapes, in the order the selector file declares them: focused first, then resting.
            forEachShapeLayer(selector) { index, layer ->
                layer.setColor(fill)
                layer.setStroke(dp(context, ComposerSpec.STROKE_DP), if (index == 0) focusStroke else stroke)
            }
        }
        editText.setTextColor(attrColor(context, R.attr.toolbarInputTextColor, R.color.composer_text_dark))
        editText.setHintTextColor(
            attrColor(context, R.attr.toolbarInputHintColor, R.color.composer_hint_dark),
        )
    }

    /**
     * Walks the shape layers of a [StateListDrawable] in declaration order.
     *
     * A selector exposes its states as a flat array rather than a list, and the shapes are reachable
     * only through it. Positional because the selector file has exactly the two states this needs and
     * the order is fixed by that file; a third state would have to be added here too, which is the
     * point of keeping both in one place.
     */
    private fun forEachShapeLayer(
        selector: StateListDrawable,
        action: (index: Int, layer: GradientDrawable) -> Unit,
    ) {
        val stateCount = selector.stateCount
        for (i in 0 until stateCount) {
            (selector.getStateDrawable(i) as? GradientDrawable)?.let { action(i, it) }
        }
    }

    /**
     * Paints [button] for its current enabled state.
     *
     * One entry point rather than `applySend` plus a separate disable path, because two functions that
     * both paint the button is how the button ends up in one state's colours while being in the other
     * state. Call it after every change to `isEnabled`.
     */
    fun setSendEnabled(button: ImageButton, context: Context, enabled: Boolean) {
        val fillAttr = if (enabled) {
            R.attr.toolbarSendBackgroundColor
        } else {
            R.attr.toolbarSendDisabledBackgroundColor
        }
        val iconAttr = if (enabled) {
            R.attr.toolbarSendIconColor
        } else {
            R.attr.toolbarSendDisabledIconColor
        }
        val fillFallback = if (enabled) R.color.composer_accent_dark else R.color.composer_send_disabled_dark
        val iconFallback = if (enabled) R.color.composer_on_accent_dark else R.color.composer_on_send_disabled_dark

        (button.background as? GradientDrawable)?.setColor(attrColor(context, fillAttr, fillFallback))
        button.imageTintList =
            ColorStateList.valueOf(attrColor(context, iconAttr, iconFallback))
        button.isEnabled = enabled
        // The glyph is drawn by the platform with an alpha of its own for a disabled view; since the
        // colours above already encode the state, that would compound and dim it twice.
        button.alpha = 1f
    }

    /**
     * Resolves a theme attribute, falling back to [fallbackRes] when the theme does not define it.
     *
     * A themed fallback rather than transparent: this bar is the only way to type into the terminal,
     * so a missing attribute must degrade to a readable field rather than an invisible one.
     */
    private fun attrColor(context: Context, attr: Int, fallbackRes: Int): Int {
        val typed = context.theme.obtainStyledAttributes(intArrayOf(attr))
        return try {
            typed.getColor(0, ContextCompat.getColor(context, fallbackRes))
        } finally {
            typed.recycle()
        }
    }

    private fun dp(context: Context, value: Float): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
