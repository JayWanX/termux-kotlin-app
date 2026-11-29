package com.termux.app.terminal

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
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
 * Child order is part of the contract the tests read: header, scroll view, footer. It is fixed by [build]
 * and asserted positionally rather than by id, because the order *is* the layout.
 *
 * Rows live in a [ScrollView] rather than a [android.widget.ListView]. The list is capped at eight
 * sessions, so recycling buys nothing. Each row shows refresh and close directly on its line — no inline
 * expansion, no overflow popup, no shadow.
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
    }

    /** Asked whether a dismiss may be honoured; the controller says no while the opening gesture ends. */
    var canDismiss: () -> Boolean = { true }

    /** Invoked when the user pushes the sheet back out towards its edge. */
    var onDismissRequest: (() -> Unit)? = null

    /** The row at [index] (zero-based) was tapped. */
    var onSessionClick: ((index: Int) -> Unit)? = null

    /** A row's refresh icon was pressed, with the session it belongs to. */
    var onRowRefresh: ((sessionId: String) -> Unit)? = null

    /** A row's close icon was pressed, with the session it belongs to. */
    var onRowClose: ((sessionId: String) -> Unit)? = null

    /** The footer's primary button. */
    var onNewSession: (() -> Unit)? = null

    /** The rows currently bound, in display order. */
    var rows: List<SessionRow> = emptyList()
        private set

    private val titleView: TextView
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
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTextColor(ContextCompat.getColor(context, R.color.panel_title))
            isAllCaps = false
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }

        hintView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(ContextCompat.getColor(context, R.color.status_muted))
            setPadding(dp(16), 0, dp(16), dp(8))
            text = context.getString(R.string.session_list_hint)
            visibility = GONE
        }

        emptyView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(ContextCompat.getColor(context, R.color.status_muted))
            setPadding(dp(16), dp(12), dp(16), dp(12))
            text = context.getString(R.string.session_list_empty)
            gravity = Gravity.CENTER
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

        addView(titleView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(16), dp(16), dp(16), dp(12))
        })
        addView(hintView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(footer(), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(16), dp(8), dp(16), dp(16))
        })
    }

    /** The panel's one emphasized action: a filled button that creates a session. */
    private fun footer(): LinearLayout = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        setPadding(dp(12), dp(12), dp(12), dp(12))
        val label = context.getString(R.string.action_new_session)
        val foreground = ContextCompat.getColor(context, R.color.panel_primary_text)
        addView(
            LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                contentDescription = label
                minimumHeight = dp(44)
                background = ContextCompat.getDrawable(context, R.drawable.panel_primary_button)
                setOnClickListener { onNewSession?.invoke() }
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
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT),
        )
    }

    /** Replaces the rows. Called on every refresh, which is cheap at eight. */
    fun submit(newRows: List<SessionRow>) {
        rows = newRows
        emptyView.visibility = if (newRows.isEmpty()) VISIBLE else GONE
        rebuildRows()
    }

    fun setTitle(title: String) {
        titleView.text = title
    }

    /** Shows or hides the one-off hint under the header. */
    fun setHintVisible(visible: Boolean) {
        hintView.visibility = if (visible) VISIBLE else GONE
    }

    private fun rebuildRows() {
        while (rowsStack.childCount > 1) rowsStack.removeViewAt(rowsStack.childCount - 1)
        rows.forEach { row -> rowsStack.addView(rowView(row)) }
    }

    private fun rowView(row: SessionRow): SessionRowView = SessionRowView(
        context,
        row,
    ).apply {
        onRowClick = { onSessionClick?.invoke(row.index - 1) }
        onRefresh = { onRowRefresh?.invoke(row.id) }
        onClose = { onRowClose?.invoke(row.id) }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    /**
     * Rounds the two corners that face into the screen.
     *
     * The same cue the assistant's sheet uses to read as something sliding over the terminal rather than a
     * second window: a square-edged panel looks like part of the terminal behind it. Clipping through the
     * outline rather than a drawable keeps the row backgrounds inside the shape.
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
}
