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
 * One row of the session list, with its inline expansion.
 *
 * A plain view rather than an adapter row, because the expansion has to survive a refresh and the list is
 * capped at eight sessions: recycling views in a list that short buys nothing, and costs the ability to keep
 * the expansion attached to a session rather than to a slot.
 *
 * Child order is part of the contract the tests rely on: index 0 is the tappable summary, and the expansion
 * bar is always the last child — present but [View.GONE] when collapsed, so toggling only flips a
 * visibility rather than rebuilding the row.
 */
class SessionRowView(
    context: Context,
    private val row: SessionRow,
    expanded: Boolean,
    /** Whether this is the only row, which decides whether "remove" is offered. See [rowActionsFor]. */
    private val isOnlySession: Boolean = false,
) : LinearLayout(context) {

    /** The summary line was tapped: switch to this session. */
    var onRowClick: (() -> Unit)? = null

    /** The `⋮` was pressed, or the row long-pressed. */
    var onToggle: (() -> Unit)? = null

    /** A button in the expansion bar was pressed. */
    var onAction: ((SessionRowAction) -> Unit)? = null

    /** The expansion bar, always the last child. */
    val actionsBar: LinearLayout

    private val rulerColor: Int

    init {
        orientation = VERTICAL
        // The left inset is wider than the right to leave room for the status rule drawn in onDraw().
        setPadding(dp(18), dp(4), dp(6), dp(6))
        setWillNotDraw(false)
        setBackgroundColor(
            if (row.isCurrent) ContextCompat.getColor(context, R.color.status_row_current) else 0x00000000
        )

        rulerColor = when {
            row.isError -> ContextCompat.getColor(context, R.color.status_exited)
            row.isRunning -> ContextCompat.getColor(context, R.color.status_running)
            row.isCurrent -> ContextCompat.getColor(context, R.color.status_accent)
            else -> 0
        }

        addView(summaryRow(), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(
            statusLine(),
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(1) },
        )
        if (row.hasSubtitle) {
            addView(
                subtitleLine(),
                LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(1) },
            )
        }

        actionsBar = actionArea()
        actionsBar.visibility = if (expanded) VISIBLE else GONE
        addView(
            actionsBar,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(4)
                leftMargin = dp(10)
                rightMargin = dp(10)
            },
        )
    }

    /** Whether the expansion is showing. */
    fun isExpanded(): Boolean = actionsBar.visibility == VISIBLE

    /** Opens or closes the expansion without rebuilding the row. */
    fun setExpanded(expanded: Boolean) {
        actionsBar.visibility = if (expanded) VISIBLE else GONE
    }

    /** The name, its index and the overflow button. */
    private fun summaryRow(): LinearLayout = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        // The tap target is this line rather than the whole row: tapping the status text below must not
        // switch sessions, and the expansion belongs to the row rather than to a stray tap.
        isClickable = true
        isFocusable = true
        background = ContextCompat.getDrawable(context, R.drawable.panel_button_bg)
        setOnClickListener { onRowClick?.invoke() }
        setOnLongClickListener { onToggle?.invoke(); true }

        addView(
            TextView(context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                text = row.name
                setTypeface(null, if (row.isCurrent) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(themeTextColor())
                setPadding(0, dp(7), dp(4), dp(2))
            },
            LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f),
        )

        addView(
            TextView(context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                text = row.index.toString()
                setTextColor(ContextCompat.getColor(context, R.color.status_muted))
            },
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT),
        )

        addView(overflowButton(), LayoutParams(dp(TOUCH_TARGET_DP), dp(TOUCH_TARGET_DP)))
    }

    /**
     * The always-visible affordance for a row's actions.
     *
     * Long-press used to be the only way in, which made the capability invisible: nothing on screen said a
     * row could be managed at all, so in practice it could not. The button costs a few dp of name width and
     * makes the interaction discoverable; the long-press stays as a shortcut for users who already knew.
     */
    private fun overflowButton(): ImageButton = ImageButton(context).apply {
        setImageResource(R.drawable.ic_more_vert)
        // Tinted per theme rather than baked into the vector, so one drawable serves both.
        imageTintList = android.content.res.ColorStateList.valueOf(
            ContextCompat.getColor(context, R.color.status_muted)
        )
        background = ContextCompat.getDrawable(context, R.drawable.panel_button_bg)
        contentDescription = context.getString(R.string.action_row_manage)
        setOnClickListener { onToggle?.invoke() }
    }

    private fun statusLine(): TextView = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        text = buildString {
            append(row.statusText)
            if (row.isCurrent) append("   current")
        }
        setTextColor(
            when {
                row.isError -> ContextCompat.getColor(context, R.color.status_exited)
                row.isCurrent -> ContextCompat.getColor(context, R.color.status_accent)
                row.isRunning -> ContextCompat.getColor(context, R.color.status_running)
                else -> ContextCompat.getColor(context, R.color.status_muted)
            },
        )
    }

    private fun subtitleLine(): TextView = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        text = row.subtitle
        setTextColor(ContextCompat.getColor(context, R.color.status_muted))
    }

    /**
     * The expansion: this session's actions, side by side.
     *
     * Two at most, which is what lets it be a row rather than a list — three or more would wrap or scroll,
     * and either of those turns an inline expansion back into the menu it replaced.
     */
    private fun actionArea(): LinearLayout = LinearLayout(context).apply {
        orientation = HORIZONTAL
        setPadding(dp(4), dp(4), dp(4), dp(4))
        setBackgroundResource(R.drawable.panel_inline_surface)

        rowActionsFor(row, isOnlySession).forEach { action ->
            addView(
                TextView(context).apply {
                    text = SessionListLabels.rowAction(context, action)
                    isAllCaps = false
                    gravity = Gravity.CENTER
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setPadding(dp(6), dp(11), dp(6), dp(11))
                    isClickable = true
                    isFocusable = true
                    background = ContextCompat.getDrawable(context, R.drawable.panel_button_bg)
                    setTextColor(
                        ContextCompat.getColor(
                            context,
                            // A destructive action must not look identical to the neutral one beside it:
                            // colour is the only signal available when the two are one tap apart.
                            if (action == SessionRowAction.FINISH || action == SessionRowAction.REMOVE) {
                                R.color.status_exited
                            } else {
                                R.color.panel_title
                            },
                        ),
                    )
                    setOnClickListener { onAction?.invoke(action) }
                },
                LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f),
            )
        }
    }

    /**
     * Draws the status rule.
     *
     * A coloured bar instead of a glyph character: the previous `●`/`○`/`×` column repeated what the status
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
            Paint().apply { isAntiAlias = true; color = rulerColor },
        )
    }

    /**
     * The panel's primary text colour.
     *
     * Read from the theme the row is actually inflated with rather than from the system's night mode or a
     * hardcoded light/dark pair: Termux lets the app theme be pinned independently of the system.
     */
    private fun themeTextColor(): Int {
        val typed = context.obtainStyledAttributes(intArrayOf(android.R.attr.textColorPrimary))
        return try {
            typed.getColor(0, ContextCompat.getColor(context, R.color.panel_title))
        } finally {
            typed.recycle()
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        /** The same target the panel's header icons use, so one number governs the whole sheet. */
        private const val TOUCH_TARGET_DP = SessionListPanelView.ICON_TARGET_DP
    }
}
