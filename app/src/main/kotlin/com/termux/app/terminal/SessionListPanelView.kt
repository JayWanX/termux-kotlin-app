package com.termux.app.terminal

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.termux.R
import kotlin.math.abs

/**
 * The session list as a side panel.
 *
 * Built in code, like the rest of the terminal chrome, so there is no layout file to keep in step with
 * the row adapter that already lives in [SessionListAdapter].
 *
 * This replaces the session list dialog. A dialog covers the terminal, which is the one thing the list
 * needs beside it: it is opened to compare what sessions are doing or to see where a switch lands, and
 * either way the terminal has to be visible while the list is up. As a panel the list also survives the
 * switch it causes, instead of closing and forcing the user to reopen it.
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

    /** The session rows. */
    val list: ListView

    /** Asked whether a dismiss may be honoured; the controller says no while the opening gesture ends. */
    var canDismiss: () -> Boolean = { true }

    /** Invoked when the user pushes the sheet back out towards its edge. */
    var onDismissRequest: (() -> Unit)? = null

    /** Invoked with the pressed action and the button, so More can anchor a popup to it. */
    var onAction: ((SessionListAction, View) -> Unit)? = null

    private var dragX = 0f
    private var dragY = 0f
    private var startX = 0f
    private var startY = 0f
    private val slopPx = TOUCH_SLOP_DP * resources.displayMetrics.density

    init {
        orientation = VERTICAL
        // The panel draws its own surface; the container it sits in stays transparent so the rounded
        // corners are not squared off behind it.
        setBackgroundColor(ContextCompat.getColor(context, R.color.panel_surface))
        applyRoundedCorners()

        list = ListView(context).apply {
            id = android.R.id.list
            choiceMode = ListView.CHOICE_MODE_SINGLE
            dividerHeight = dp(1)
        }
        addView(list, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        addView(
            View(context).apply {
                setBackgroundColor(ContextCompat.getColor(context, R.color.status_row_current))
            },
            LayoutParams(LayoutParams.MATCH_PARENT, dp(1)),
        )

        addView(actionBar(), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    /** The title row, built here so the sheet owns its own spacing. */
    fun buildHeader(): TextView = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        setTextColor(ContextCompat.getColor(context, R.color.panel_title))
        isAllCaps = false
        setTypeface(typeface, Typeface.BOLD)
        setPadding(dp(16), dp(14), dp(16), dp(8))
    }

    /**
     * The action row under the list.
     *
     * Reuses [SessionListActions.bar] so the panel offers exactly what the dialog did — More, New, Close
     * — with the same sentence-case labels. Moving the list out of a dialog must not quietly change which
     * actions exist.
     */
    private fun actionBar(): LinearLayout = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(6), dp(4), dp(6), dp(4))
        SessionListActions.bar(context).forEach { spec ->
            addView(
                TextView(context).apply {
                    text = spec.label
                    isAllCaps = false
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    gravity = Gravity.CENTER
                    setPadding(dp(8), dp(10), dp(8), dp(10))
                    isClickable = true
                    isFocusable = true
                    setTextColor(
                        ContextCompat.getColor(
                            context,
                            if (spec.emphasized) R.color.status_accent else R.color.status_muted,
                        ),
                    )
                    setOnClickListener { view -> onAction?.invoke(spec.action, view) }
                },
                LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f),
            )
        }
    }

    /**
     * Rounds the two corners that face into the screen.
     *
     * The same cue the assistant's sheet uses to read as something sliding over the terminal rather than
     * a second window: a square-edged panel looks like part of the terminal behind it. Clipping through
     * the outline rather than a drawable keeps the row backgrounds and the divider inside the shape.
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
     * Done in [dispatchTouchEvent] rather than [onInterceptTouchEvent] or a touch listener. A ViewGroup
     * only calls `onInterceptTouchEvent` for events after the DOWN when a child claimed that DOWN, so an
     * intercept-based watcher is blind to a drag over anything that does not consume touches, and a
     * listener on this ViewGroup is never consulted while a child handles the event. `dispatchTouchEvent`
     * is called for every event, and passing it straight to `super` keeps the panel a pure observer:
     * taps, row selection and scrolling behave exactly as before, and the sheet closes on the release.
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

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
