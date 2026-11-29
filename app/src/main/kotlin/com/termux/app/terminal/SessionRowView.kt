package com.termux.app.terminal

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.termux.R

/**
 * One row of the session list.
 *
 * A plain view rather than an adapter row, because the list is capped at eight sessions and recycling
 * buys nothing.
 *
 * Child order: index 0 is the tappable summary; the refresh and close icons sit at the right end of the
 * same line, not in a separate expansion strip.
 */
class SessionRowView(
    context: Context,
    private val row: SessionRow,
) : LinearLayout(context) {

    /** The row was tapped: switch to this session. */
    var onRowClick: (() -> Unit)? = null

    /** The refresh icon was pressed. */
    var onRefresh: (() -> Unit)? = null

    /** The close icon was pressed. */
    var onClose: (() -> Unit)? = null

    private val rulerColor: Int

    init {
        orientation = VERTICAL
        setPadding(dp(16), dp(10), dp(12), dp(10))
        setWillNotDraw(false)
        setBackgroundColor(
            if (row.isCurrent) ContextCompat.getColor(context, R.color.status_row_current) else 0x00000000
        )

        rulerColor = when {
            row.isError -> ContextCompat.getColor(context, R.color.status_exited)
            row.isRunning -> ContextCompat.getColor(context, R.color.status_running)
            else -> 0
        }

        addView(summaryRow(), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    /** The name, its status, and the refresh / close icons on one line. */
    private fun summaryRow(): LinearLayout = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isClickable = true
        isFocusable = true
        background = ContextCompat.getDrawable(context, R.drawable.panel_button_bg)
        setOnClickListener { onRowClick?.invoke() }

        // Status dot: green for running, red for dead, nothing otherwise.
        addView(
            View(context).apply {
                layoutParams = LayoutParams(dp(8), dp(8)).apply { rightMargin = dp(10) }
                setBackgroundColor(if (rulerColor != 0) rulerColor else 0)
            },
            LayoutParams(dp(8), dp(8)).apply { rightMargin = dp(10) }
        )

        // Session name.
        addView(
            TextView(context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                setTypeface(null, if (row.isCurrent) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(ContextCompat.getColor(context, R.color.panel_title))
                text = row.name
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
            LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        )

        // Status text, e.g. "current · running".
        addView(
            TextView(context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(ContextCompat.getColor(context, R.color.status_muted))
                text = row.statusText
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(8), 0, 0, 0)
            },
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
        )

        addView(iconButton(R.drawable.ic_refresh, R.string.action_row_refresh) { onRefresh?.invoke() })
        addView(iconButton(R.drawable.ic_close, R.string.action_row_close) { onClose?.invoke() })
    }

    private fun iconButton(icon: Int, description: Int, onClick: () -> Unit): ImageButton =
        ImageButton(context).apply {
            setImageResource(icon)
            contentDescription = context.getString(description)
            isClickable = true
            isFocusable = true
            scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
            imageTintList = android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(context, R.color.status_muted)
            )
            background = ContextCompat.getDrawable(context, R.drawable.panel_button_bg)
            setOnClickListener { onClick() }
        }

    /**
     * Draws the status rule along the left edge.
     *
     * A coloured bar instead of a glyph character: the previous ●/○/× column repeated what the status
     * word underneath already said, and glyphs render inconsistently across fonts.
     */
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (rulerColor == 0) return
        val inset = dp(6)
        val width = dp(3)
        canvas.drawRoundRect(
            inset.toFloat(),
            inset.toFloat(),
            (inset + width).toFloat(),
            (height - inset).toFloat(),
            width / 2f,
            width / 2f,
            Paint().apply { isAntiAlias = true; color = rulerColor }
        )
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
