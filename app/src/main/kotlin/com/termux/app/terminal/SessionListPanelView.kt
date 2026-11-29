package com.termux.app.terminal

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.termux.R
import kotlin.math.abs

/**
 * The session list as a side panel.
 *
 * Built in code, like the rest of the terminal chrome, so there is no layout file to keep in step with the
 * row structure.
 *
 * Child order is part of the contract the tests read: header, header overflow, hint, scroll view, divider,
 * footer. It is fixed by [build] and asserted positionally rather than by id, because the order *is* the
 * layout — a header that moved below the list would pass an id lookup and be visibly wrong.
 *
 * Rows live in a [ScrollView] rather than a [android.widget.ListView]. The list is capped at eight
 * sessions, so recycling buys nothing, and an inline expansion inside a ListView means multiple view types
 * plus a position map that goes stale the moment a session appears. Stacking the rows keeps an expansion
 * attached to its session.
 */
class SessionListPanelView(
    context: Context,
    /** Which edge the sheet is anchored to, and which way a dismiss drag goes. */
    val side: PanelSide,
) : LinearLayout(context) {

    companion object {
        /** Travel that counts as a deliberate dismiss. Matches the assistant's, so both sheets feel alike. */
        const val DISMISS_THRESHOLD_DP = 32f

        /** How much the vertical may contribute to a dismiss drag before it reads as a scroll. */
        const val DISMISS_MAX_VERTICAL_RATIO = 0.67f

        /** Movement past which a touch is a drag rather than a tap on a row. */
        const val TOUCH_SLOP_DP = 8f

        /** Radius of the corners facing the terminal. */
        const val CORNER_RADIUS_DP = 14f

        /** Edge length of an icon target. Below this the overflow button is a mis-tap magnet. */
        const val ICON_TARGET_DP = 44
    }

    /** Asked whether a dismiss may be honoured; the controller says no while the opening gesture ends. */
    var canDismiss: () -> Boolean = { true }

    /** Invoked when the user pushes the sheet back out towards its edge. */
    var onDismissRequest: (() -> Unit)? = null

    /** The row at [index] (zero-based) was tapped. */
    var onSessionClick: ((index: Int) -> Unit)? = null

    /** A button in an expanded row was pressed, with the session it belongs to. */
    var onRowAction: ((action: SessionRowAction, sessionId: String) -> Unit)? = null

    /** A button in the expanded header overflow was pressed. */
    var onPanelAction: ((action: SessionPanelAction) -> Unit)? = null

    /** The header's close button. */
    var onClose: (() -> Unit)? = null

    /** The footer's primary button. */
    var onNewSession: (() -> Unit)? = null

    /** The rows currently bound, in display order. */
    var rows: List<SessionRow> = emptyList()
        private set

    /** Which part of the panel is open. Kept in its own object so the rules are testable without a view. */
    private val expansion = SessionPanelExpansion()

    private val titleView: TextView
    private val headerOverflow: LinearLayout
    private val hintView: TextView
    private val emptyView: TextView
    private val rowsStack: LinearLayout

    private var dragX = 0f
    private var dragY = 0f
    private var startX = 0f
    private var startY = 0f
    private val slopPx = TOUCH_SLOP_DP * resources.displayMetrics.density

    init {
        orientation = VERTICAL
        // The panel draws its own surface; the container it sits in is the scrim, and a sheet that did not
        // paint a background would be unreadable over a dark terminal.
        setBackgroundColor(ContextCompat.getColor(context, R.color.panel_surface))
        applyRoundedCorners()

        titleView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(ContextCompat.getColor(context, R.color.panel_title))
            isAllCaps = false
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }

        headerOverflow = expansionBar()
        headerOverflow.visibility = GONE

        hintView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(ContextCompat.getColor(context, R.color.status_muted))
            setPadding(dp(16), 0, dp(16), dp(8))
            // Static text, so it is read once here; whether it shows is the caller's question, and the
            // answer is a boolean rather than a nullable string the caller has to reconstruct.
            text = context.getString(R.string.session_list_hint)
            visibility = GONE
        }

        emptyView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(ContextCompat.getColor(context, R.color.status_muted))
            setPadding(dp(16), dp(12), dp(16), dp(12))
            text = context.getString(R.string.session_list_empty)
            visibility = if (rows.isEmpty()) VISIBLE else GONE
        }

        rowsStack = LinearLayout(context).apply {
            orientation = VERTICAL
            addView(
                emptyView,
                LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT),
            )
        }

        val scroll = ScrollView(context).apply {
            isFillViewport = true
            addView(rowsStack, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        addView(header(), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(headerOverflow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(12), 0, dp(12), dp(6))
        })
        addView(hintView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(
            View(context).apply {
                setBackgroundColor(ContextCompat.getColor(context, R.color.panel_stroke))
            },
            LayoutParams(LayoutParams.MATCH_PARENT, dp(1)),
        )
        addView(footer(), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    /** Title, then the two header controls: overflow first (it acts on the list), close last (it leaves). */
    private fun header(): LinearLayout {
        val overflow = iconButton(R.drawable.ic_more_horiz, R.string.action_session_list_more) { toggleHeader() }
        val close = iconButton(R.drawable.ic_close, R.string.action_session_list_close) { onClose?.invoke() }
        return LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(6), dp(2))
            addView(titleView, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            addView(overflow, iconTarget())
            addView(close, iconTarget())
        }
    }

    /**
     * The panel's one emphasized action.
     *
     * Filled rather than a text button: the bar this replaces had three text buttons of equal weight, so
     * finding the wanted action meant reading all three labels.
     */
    private fun footer(): LinearLayout = LinearLayout(context).apply {
        orientation = HORIZONTAL
        setPadding(dp(12), dp(8), dp(12), dp(10))
        val label = context.getString(R.string.action_new_session)
        val foreground = ContextCompat.getColor(context, R.color.panel_primary_text)
        addView(
            LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(12), dp(12), dp(12))
                isClickable = true
                isFocusable = true
                contentDescription = label
                minimumHeight = dp(ICON_TARGET_DP)
                background = ContextCompat.getDrawable(context, R.drawable.panel_primary_button)
                setOnClickListener { onNewSession?.invoke() }
                // The plus is what makes the button findable without reading it; the accent fill alone
                // only says "important". Tinted rather than a fixed-colour vector, because the accent is
                // dark in the light theme and bright in the dark one, so one vector cannot suit both.
                addView(
                    android.widget.ImageView(context).apply {
                        setImageResource(R.drawable.ic_add)
                        imageTintList = android.content.res.ColorStateList.valueOf(foreground)
                        contentDescription = null
                    },
                    LayoutParams(dp(18), dp(18)).apply { rightMargin = dp(8) },
                )
                addView(
                    TextView(context).apply {
                        text = label
                        isAllCaps = false
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                        setTextColor(foreground)
                    },
                )
            },
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT),
        )
    }

    /** Replaces the rows. Called on every refresh, which is cheap at eight and keeps an open panel honest. */
    fun submit(newRows: List<SessionRow>) {
        rows = newRows
        // A row whose session is gone takes its expansion with it; leaving it set would re-open the strip on
        // whichever session happened into that slot next.
        expansion.prune(newRows.map { it.id })
        emptyView.visibility = if (newRows.isEmpty()) VISIBLE else GONE
        rebuildRows()
        rebuildHeaderOverflow()
    }

    fun setTitle(title: String) {
        titleView.text = title
    }

    /** Shows or hides the one-off hint under the header. */
    fun setHintVisible(visible: Boolean) {
        hintView.visibility = if (visible) VISIBLE else GONE
    }

    /** The session whose strip is open, or null. */
    val expandedRowId: String? get() = expansion.rowId

    /** Whether the header overflow is open. Mutually exclusive with [expandedRowId] by construction. */
    val headerExpanded: Boolean get() = expansion.isHeaderExpanded()

    /** Opens [id]'s strip, closing anything else that was open. */
    fun toggleRow(id: String) {
        expansion.toggleRow(id)
        headerOverflow.visibility = if (headerExpanded) VISIBLE else GONE
        applyExpansions()
    }

    /** Opens or closes the panel-wide strip. */
    fun toggleHeader() {
        expansion.toggleHeader()
        headerOverflow.visibility = if (headerExpanded) VISIBLE else GONE
        applyExpansions()
    }

    /** Closes everything. Called when the panel is hidden so it never opens mid-expansion. */
    fun collapseAll() {
        expansion.collapse()
        headerOverflow.visibility = GONE
        applyExpansions()
    }

    private fun rebuildRows() {
        // The empty label holds index 0; rows follow, so a rebuild drops everything after it rather than the
        // whole stack.
        while (rowsStack.childCount > 1) rowsStack.removeViewAt(rowsStack.childCount - 1)
        rows.forEach { row -> rowsStack.addView(rowView(row)) }
    }

    private fun rowView(row: SessionRow): SessionRowView = SessionRowView(
        context,
        row,
        expanded = expansion.isRowExpanded(row.id),
        isOnlySession = rows.size == 1,
    ).apply {
        onRowClick = { onSessionClick?.invoke(row.index - 1) }
        // Long-press does what the visible button does. It used to be the only way in, which is why nobody
        // found it; keeping it working costs nothing for the people who already knew.
        onToggle = { toggleRow(row.id) }
        onAction = { action ->
            collapseAll()
            onRowAction?.invoke(action, row.id)
        }
    }

    /**
     * Flips each row's strip without rebuilding the rows.
     *
     * Rebuilding would be simpler but wrong in one visible way: a row is rebuilt from its [SessionRow], so
     * the tap that opened a strip would replace the view the finger is still touching, and the panel would
     * eat the next tap.
     */
    private fun applyExpansions() {
        // Index 0 of the stack is the empty-state label; rows follow in binding order.
        rows.forEachIndexed { position, row ->
            val view = rowsStack.getChildAt(position + 1) as? SessionRowView ?: return@forEachIndexed
            view.setExpanded(row.id == expansion.rowId)
        }
    }

    private fun rebuildHeaderOverflow() {
        headerOverflow.removeAllViews()
        panelActionsFor(rows.size).forEach { action ->
            headerOverflow.addView(
                actionButton(
                    SessionListLabels.panelAction(context, action),
                    // Only the kills are destructive; tinting the template entry as well would make the
                    // whole overflow look dangerous and stop the colour meaning anything.
                    destructive = action != SessionPanelAction.NEW_FROM_TEMPLATE,
                ) {
                    collapseAll()
                    onPanelAction?.invoke(action)
                },
                LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    setMargins(dp(2), dp(2), dp(2), dp(2))
                },
            )
        }
        headerOverflow.visibility = if (headerExpanded) VISIBLE else GONE
    }

    /**
     * The bordered box the panel-wide actions are drawn in. Flat: see panel_inline_surface.
     *
     * Stacked vertically rather than side by side like a row's strip: the overflow has three entries and a
     * three-way split of a 260dp panel leaves each label too narrow to read.
     */
    private fun expansionBar(): LinearLayout = LinearLayout(context).apply {
        orientation = VERTICAL
        setPadding(dp(4), dp(4), dp(4), dp(4))
        setBackgroundResource(R.drawable.panel_inline_surface)
    }

    private fun actionButton(label: String, destructive: Boolean, onClick: () -> Unit): TextView =
        TextView(context).apply {
            text = label
            isAllCaps = false
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(10), dp(11), dp(10), dp(11))
            isClickable = true
            isFocusable = true
            background = ContextCompat.getDrawable(context, R.drawable.panel_button_bg)
            setTextColor(
                ContextCompat.getColor(
                    context,
                    // A destructive action must not look identical to the neutral one beside it: colour is
                    // the only signal available when the two are one tap apart.
                    if (destructive) R.color.status_exited else R.color.panel_title,
                ),
            )
            setOnClickListener { onClick() }
        }

    private fun iconButton(icon: Int, description: Int, onClick: () -> Unit): ImageButton =
        ImageButton(context).apply {
            setImageResource(icon)
            contentDescription = context.getString(description)
            isClickable = true
            isFocusable = true
            scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
            imageTintList = android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(context, R.color.status_muted),
            )
            background = ContextCompat.getDrawable(context, R.drawable.panel_button_bg)
            setOnClickListener { onClick() }
        }

    private fun iconTarget(): LayoutParams = LayoutParams(dp(ICON_TARGET_DP), dp(ICON_TARGET_DP))

    /**
     * Rounds the two corners that face into the screen.
     *
     * The same cue the assistant's sheet uses to read as something sliding over the terminal rather than a
     * second window: a square-edged panel looks like part of the terminal behind it. Clipping through the
     * outline rather than a drawable keeps the row backgrounds and the divider inside the shape.
     */
    private fun applyRoundedCorners() {
        val radius = CORNER_RADIUS_DP * resources.displayMetrics.density
        clipToOutline = true
        outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(view: View, outline: android.graphics.Outline) {
                val left = if (side == PanelSide.LEFT) -radius else 0f
                val right = if (side == PanelSide.LEFT) view.width.toFloat() else view.width.toFloat() + radius
                outline.setRoundRect(left.toInt(), 0, right.toInt(), view.height, radius)
            }
        }
    }

    /**
     * Watches for a push back towards the edge.
     *
     * Done in [dispatchTouchEvent] rather than [onInterceptTouchEvent] or a touch listener. A ViewGroup only
     * calls `onInterceptTouchEvent` for events after the DOWN when a child claimed that DOWN, so an
     * intercept-based watcher is blind to a drag over anything that does not consume touches, and a listener
     * on this ViewGroup is never consulted while a child handles the event. `dispatchTouchEvent` is called
     * for every event, and passing it straight to `super` keeps the panel a pure observer: taps, row
     * selection and scrolling behave exactly as before, and the sheet closes on the release.
     */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        trackDismiss(ev)
        return super.dispatchTouchEvent(ev)
    }

    private fun trackDismiss(ev: MotionEvent) {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragX = 0f
                dragY = 0f
                startX = ev.x
                startY = ev.y
            }

            MotionEvent.ACTION_MOVE -> {
                dragX = ev.x - startX
                dragY = ev.y - startY
            }

            MotionEvent.ACTION_UP -> {
                val travelled = abs(dragX) > slopPx || abs(dragY) > slopPx
                val dx = dragX
                val dy = dragY
                dragX = 0f
                dragY = 0f
                if (travelled && canDismiss() && PanelGesture.shouldClose(
                        accumulatedDx = dx,
                        side = side,
                        thresholdPx = DISMISS_THRESHOLD_DP * resources.displayMetrics.density,
                        accumulatedDy = dy,
                        maxVerticalRatio = DISMISS_MAX_VERTICAL_RATIO,
                    )
                ) {
                    onDismissRequest?.invoke()
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                dragX = 0f
                dragY = 0f
            }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
