package com.termux.app.terminal

import android.content.Context
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Shows the session list as a side panel.
 *
 * Takes a container the caller has already mounted, exactly like [com.termux.app.ai.AiPanelController],
 * so the view-tree plumbing (relative rules, the toolbar anchor) stays in the activity where the
 * terminal's layout is known, and this class is testable against a plain FrameLayout.
 *
 * Mirrors the assistant's controller rather than sharing code with it: that one drives a Compose view and
 * an agent session, and forcing a plain-view list through the same interface would produce two
 * implementations that each ignore half of it.
 */
class SessionListPanelController(
    private val context: Context,
    private val container: FrameLayout,
    /** Which edge the sheet is anchored to; decides the slide direction and the dismiss sign. */
    private val side: PanelSide = PanelSide.LEFT,
) {

    companion object {
        /** Slide duration; matches the assistant's so the two sheets feel like one UI. */
        private const val ANIMATION_MS = 180L

        /**
         * How long after a show the dismiss gesture stays disarmed.
         *
         * The panel opens under a finger that is still moving, so without a pause the tail of the opening
         * drag closes the sheet that has only just appeared.
         */
        private const val DISMISS_ARM_DELAY_MS = 250L

        /**
         * How far from its edge a drag may start and count as reaching for the panel.
         *
         * The same width the assistant uses on the right, for the same reason: the system claims the
         * outermost ~20dp for Back and an app can only reclaim part of that, so the accepted zone has to
         * begin further in than the system's own.
         */
        const val EDGE_ZONE_DP = 56f

        /** Horizontal travel that counts as a deliberate open. */
        const val OPEN_THRESHOLD_DP = 18f

        /** Vertical travel still tolerated during an open drag. */
        const val MAX_DRIFT_DP = 40f

        /** The vertical drift must stay below this fraction of the horizontal travel. */
        const val MAX_VERTICAL_TO_HORIZONTAL = 0.8f
    }

    /** What the panel can ask of the session client. */
    interface Listener {
        /** The user tapped the row at [index]. */
        fun onSessionClicked(index: Int)

        /** The user held a row; return true when handled. */
        fun onSessionLongClicked(index: Int): Boolean

        /** A button on the action bar was pressed, other than Close. */
        fun onAction(action: SessionListAction, anchor: View)

        /** The rows to show, rebuilt on every refresh. */
        fun rows(): List<SessionRow>

        /** The header title, which tracks the session count. */
        fun title(): String
    }

    var listener: Listener? = null

    private val panel: SessionListPanelView = SessionListPanelView(context, side)
    private val headerView: TextView = panel.buildHeader()

    private var visible = false

    /** When the panel was last shown; drives the dismiss cooldown. */
    private var openedAtMs = 0L

    init {
        panel.list.adapter = SessionListAdapter(context)
        panel.list.setOnItemClickListener { _, _, position, _ ->
            listener?.onSessionClicked(position)
        }
        panel.list.setOnItemLongClickListener { _, _, position, _ ->
            listener?.onSessionLongClicked(position) ?: false
        }
        panel.canDismiss = { SystemClock.elapsedRealtime() - openedAtMs >= DISMISS_ARM_DELAY_MS }
        panel.onDismissRequest = { hide() }
        panel.onAction = { action, anchor ->
            when (action) {
                SessionListAction.CLOSE -> hide()
                else -> listener?.onAction(action, anchor)
            }
        }
        panel.addView(headerView, 0, LinearLayout.LayoutParams(-1, -2))

        container.addView(
            panel,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
                if (side == PanelSide.LEFT) Gravity.START else Gravity.END,
            ),
        )
        container.visibility = View.GONE
    }

    fun isVisible(): Boolean = visible

    fun toggle() {
        if (visible) hide() else show()
    }

    /**
     * Shows the panel.
     *
     * Rows are rebuilt here rather than cached: sessions start and exit while the panel is closed, and a
     * list that opens stale is worse than one that opens a frame late.
     */
    fun show() {
        refresh()
        container.visibility = View.VISIBLE
        panel.visibility = View.VISIBLE
        visible = true
        openedAtMs = SystemClock.elapsedRealtime()

        container.animate().cancel()
        // Slide in from its own edge, so the movement says where the panel came from.
        val offscreen = container.width.toFloat() * side.dismissDirection()
        container.translationX = if (container.width > 0) offscreen else 0f
        container.alpha = 0.7f
        container.animate()
            .translationX(0f)
            .alpha(1f)
            .setDuration(ANIMATION_MS)
            .setInterpolator(android.view.animation.DecelerateInterpolator())
            .start()
    }

    /** Hides the panel, sliding it back out the way it came. */
    fun hide() {
        visible = false
        val onHidden = {
            // Only collapse if nothing re-opened the panel mid-animation.
            if (!visible) {
                panel.visibility = View.GONE
                container.visibility = View.GONE
                container.alpha = 1f
                container.translationX = 0f
            }
        }
        val width = container.width
        if (width <= 0) {
            onHidden()
            return
        }
        container.animate().cancel()
        container.animate()
            .translationX(width.toFloat() * side.dismissDirection())
            .alpha(0.7f)
            .setDuration(ANIMATION_MS)
            .setInterpolator(android.view.animation.AccelerateInterpolator())
            .withEndAction(onHidden)
            .start()
    }

    /** Rebinds rows and the header. Safe to call while hidden, and cheap enough to call often. */
    fun refresh() {
        val listener = this.listener ?: return
        val rows = listener.rows()
        (panel.list.adapter as? SessionListAdapter)?.submit(rows)
        headerView.text = listener.title()
    }

    /** Releases the panel from its container. The caller removes the container itself. */
    fun dispose() {
        container.removeView(panel)
        visible = false
    }

    /** The sheet, so a test can drive its gesture without a device. */
    fun panelView(): SessionListPanelView = panel

    /**
     * Whether a drag starting at [startX] in a root of [rootWidthPx] belongs to this panel's edge.
     *
     * Exposed so the activity's single touch observer can route one edge here and the other to the
     * assistant, instead of two observers competing for the same event stream.
     */
    fun wantsEdgeGesture(startX: Float, rootWidthPx: Int): Boolean =
        PanelGesture.startsInEdgeZone(
            startX = startX,
            rootWidthPx = rootWidthPx,
            side = side,
            innerWidthPx = EDGE_ZONE_DP * density(),
        )

    /** Whether a tracked drag has become an open. */
    fun shouldOpen(deltaX: Float, dyDriftPx: Float): Boolean = PanelGesture.shouldOpen(
        deltaX = deltaX,
        side = side,
        thresholdPx = OPEN_THRESHOLD_DP * density(),
        dyDriftPx = dyDriftPx,
        maxDriftPx = MAX_DRIFT_DP * density(),
        maxVerticalToHorizontal = MAX_VERTICAL_TO_HORIZONTAL,
    )

    /** Width of the strip this panel wants kept away from the system Back gesture. */
    fun edgeExclusionWidth(): Int = (EDGE_ZONE_DP * density()).toInt()

    private fun density(): Float = context.resources.displayMetrics.density
}
