package com.termux.app.terminal.io

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.widget.EditText
import android.widget.ImageButton
import androidx.core.content.ContextCompat
import com.termux.R

/**
 * Paints the terminal toolbar's composer to match the assistant's.
 *
 * The two composers are the same control on the same screen — one writes a command to the shell, the
 * other a question to the model — so they share a shape, a fill, a border and a send button. Before
 * this, the toolbar's field was white at 8% alpha with a 15% border while the assistant's was the
 * palette's surfaceVariant with a 35% border, so they looked like two different apps.
 *
 * The colours are resolved at bind time rather than baked into the shape drawables: a `shape` cannot
 * reference theme attributes, and the fill has to follow the terminal's light/dark state, which only
 * the activity theme knows.
 */
object ToolbarComposerStyle {

    /** Applies the container fill, border, text and hint colours to [editText]. */
    fun applyInput(editText: EditText, context: Context) {
        val fill = attrColor(context, R.attr.toolbarInputBackgroundColor, R.color.composer_surface_dark)
        val stroke = attrColor(context, R.attr.toolbarInputStrokeColor, R.color.composer_stroke_dark)
        (editText.background as? GradientDrawable)?.apply {
            setColor(fill)
            setStroke(dp(context, 1f), stroke)
        }
        editText.setTextColor(attrColor(context, R.attr.toolbarInputTextColor, R.color.composer_text_dark))
        editText.setHintTextColor(
            attrColor(context, R.attr.toolbarInputHintColor, R.color.composer_hint_dark),
        )
    }

    /**
     * Applies the circular fill and a contrasting icon to [button].
     *
     * The glyph colour comes from the theme rather than being assumed black or white: the fill is the
     * palette's accent, and which of the two reads better on it differs between the variants.
     */
    fun applySend(button: ImageButton, context: Context) {
        (button.background as? GradientDrawable)?.setColor(
            attrColor(context, R.attr.toolbarSendBackgroundColor, R.color.composer_accent_dark),
        )
        val icon = attrColor(context, R.attr.toolbarSendIconColor, R.color.composer_on_accent_dark)
        button.imageTintList = ColorStateList.valueOf(icon)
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
