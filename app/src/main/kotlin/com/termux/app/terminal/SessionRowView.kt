package com.termux.app.terminal

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import com.termux.shared.theme.TermuxUiColorScheme

/**
 * One row of the session list.
 *
 * A plain view rather than an adapter row, because the list is capped at eight sessions and recycling
 * buys nothing.
 *
 * The row states everything visually instead of in a status line:
 *
 * - **Which session is current** — a tinted surface plus a bright accent rule down the leading edge,
 *   so the eye finds it without reading.
 * - **Whether it is running or dead** — the same rule takes the palette's green/red, and a small
 *   filled dot sits beside the name.
 * - **Whether it is a different session at all** — the position badge on the trailing side.
 *
 * The status line that used to spell out "idle · current" and repeat the working directory is gone.
 * Both facts are now shapes and colours; the working directory is still available by opening the
 * session, where it is useful anyway.
 *
 * Child order: index 0 is the tappable summary line, index 1 is the actions strip. The strip is
 * always present but [View.GONE] when collapsed, so toggling flips a visibility rather than
 * rebuilding the row and losing the animation.
 */
class SessionRowView(
    context: Context,
    private val row: SessionRow,
    private val palette: TermuxUiColorScheme.Scheme,
    /** Whether this is the only row, which decides whether a destructive action is offered. */
    private val isOnlySession: Boolean = false,
) : LinearLayout(context) {

    companion object {
        /** Radius of the row's own surface. */
        private const val ROW_RADIUS_DP = 10

        /** Radius of each button in the actions strip. */
        private const val BUTTON_RADIUS_DP = 8
    }

    /** The summary line was tapped: switch to this session. */
    var onRowClick: (() -> Unit)? = null

    /** The `⋮` was pressed, or the row was long-pressed. */
    var onToggle: (() -> Unit)? = null

    /** A button in the actions strip was pressed. */
    var onAction: ((SessionRowAction) -> Unit)? = null

    /** The actions strip, always the second child. */
    val actionsBar: LinearLayout

    /** Whether the strip is currently shown. */
    var isExpanded: Boolean = false
        private set

    /**
     * The colour of the leading status rule.
     *
     * Zero means "nothing to say", which is the ordinary idle case: a rule on every row would be a
     * column of noise rather than a signal.
     */
    private val ruleColor: Int = when {
        row.isError -> palette.error
        // The running colour is the palette's own accent rather than the terminal's ANSI green: ANSI
        // greens are tuned to be terminal text and several of them vanish on these surfaces.
        row.isRunning -> TerminalPalette.mix(palette.primary, 0xFF4ADE80.toInt(), 0.5f)
        row.isCurrent -> palette.primary
        else -> 0
    }

    init {
        orientation = VERTICAL

        // The row gets its own rounded surface: with the status line gone, the tinted block is what
        // separates one session from the next. A bare full-width background reads as a table row, and
        // two adjacent ones merge into a single block.
        background = GradientDrawable().apply {
            cornerRadius = dp(ROW_RADIUS_DP).toFloat()
            // A tint rather than a block of accent: the row has to read as selected, not as a button.
            setColor(if (row.isCurrent) TerminalPalette.mix(palette.surface, palette.primary, 0.10f) else 0x00000000)
        }
        setPadding(dp(10), dp(1), dp(4), dp(1))

        addView(summaryRow(), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        actionsBar = actionsRow()
        addView(actionsBar, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        actionsBar.visibility = GONE
    }

    /** The name, its state dot, the position badge and the `⋮`, all on one line. */
    private fun summaryRow(): LinearLayout = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isClickable = true
        isFocusable = true
        minimumHeight = dp(52)

        // Long-press is the second way into the actions, so the affordance is not limited to a 30dp
        // icon: on a phone the thumb is already on the row when the user decides to act on it.
        setOnClickListener { onRowClick?.invoke() }
        setOnLongClickListener {
            onToggle?.invoke()
            true
        }

        // State dot. Filled for running, ringed for dead, absent for idle-but-alive: a dot on every
        // row would make the one that matters indistinguishable.
        if (row.isRunning || row.isError) {
            addView(
                View(context).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(if (row.isError) palette.error else ruleColor)
                    }
                },
                LayoutParams(dp(7), dp(7)).apply { rightMargin = dp(8) },
            )
        }

        addView(
            TextView(context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setTextColor(if (row.isError) palette.onSurfaceMuted else palette.onSurface)
                setTypeface(null, if (row.isCurrent) Typeface.BOLD else Typeface.NORMAL)
                text = row.name
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
            LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f),
        )

        // The session number: the keyboard shortcut, and how a row is referred to in deictic use
        // ("the second one"). Muted, because it is a reference rather than content.
        addView(
            TextView(context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(palette.onSurfaceMuted)
                text = row.index.toString()
                gravity = Gravity.CENTER
            },
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                leftMargin = dp(6)
                rightMargin = dp(2)
            },
        )

        addView(iconButton(com.termux.R.drawable.ic_more_vert, "More actions") { onToggle?.invoke() })
    }

    /**
     * The action buttons, revealed one row at a time.
     *
     * Laid out as separate pills with a gap between them, rather than the previous single container
     * split by rules: two labels inside one rounded box read as one two-word button, and the
     * destructive one sat flush against its neighbour, so it was the easier of the two to hit by
     * accident. A gap plus its own fill makes each target unmistakably its own.
     *
     * Left-aligned at natural width rather than stretched to equal thirds: three full-width slabs
     * under a single name look like a form, and the longest label sets a height nothing else needs.
     */
    private fun actionsRow(): LinearLayout = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(1), 0, dp(7))

        val actions = rowActionsFor(row, isOnlySession)
        actions.forEachIndexed { index, action ->
            addView(
                actionButton(action),
                LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                    if (index > 0) leftMargin = dp(6)
                },
            )
        }
    }

    /** One action, styled as a quiet pill so it reads as secondary to the row it belongs to. */
    private fun actionButton(action: SessionRowAction): LinearLayout {
        val destructive = action == SessionRowAction.CLOSE || action == SessionRowAction.FINISH
        val tint = if (destructive) palette.error else palette.primary
        val label = SessionListLabels.rowAction(context, action)

        return LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            contentDescription = label
            minimumHeight = dp(32)
            setPadding(dp(12), 0, dp(12), 0)
            background = GradientDrawable().apply {
                cornerRadius = dp(BUTTON_RADIUS_DP).toFloat()
                // Tinted just enough to read as a surface: a solid accent fill would make three equal
                // calls to action out of what are, in practice, one primary and two secondary.
                setColor(TerminalPalette.mix(palette.surfaceVariant, tint, 0.10f))
            }
            setOnClickListener { onAction?.invoke(action) }

            addView(
                TextView(context).apply {
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setTextColor(tint)
                    text = label
                    isAllCaps = false
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                },
            )
        }
    }

    private fun iconButton(icon: Int, description: String, onClick: () -> Unit): ImageButton =
        ImageButton(context).apply {
            setImageResource(icon)
            contentDescription = description
            isClickable = true
            isFocusable = true
            layoutParams = LayoutParams(dp(28), dp(28))
            setPadding(dp(7), dp(7), dp(7), dp(7))
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            imageTintList = android.content.res.ColorStateList.valueOf(palette.onSurfaceMuted)
            background = null
            setOnClickListener { onClick() }
        }

    /** Shows or hides the actions strip. */
    fun setExpanded(expanded: Boolean) {
        isExpanded = expanded
        actionsBar.visibility = if (expanded) VISIBLE else GONE
    }

    /**
     * Draws the status rule down the leading edge.
     *
     * A coloured bar instead of a glyph: glyphs render inconsistently across fonts, and the rule can
     * encode "current" and "running" at once by taking the brighter of the two colours.
     */
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (ruleColor == 0) return
        val inset = dp(3)
        val width = dp(3)
        canvas.drawRoundRect(
            inset.toFloat(),
            (inset + dp(4)).toFloat(),
            (inset + width).toFloat(),
            (height - inset - dp(4)).toFloat(),
            width / 2f,
            width / 2f,
            Paint().apply { isAntiAlias = true; color = ruleColor },
        )
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
