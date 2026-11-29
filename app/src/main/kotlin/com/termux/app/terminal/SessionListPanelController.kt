package com.termux.app.terminal

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import androidx.core.content.ContextCompat
import com.termux.R

/**
 * Shows the session list as a side panel.
 *
 * Takes a container the caller has already mounted, exactly like [com.termux.app.ai.AiPanelController], so
 * the view-tree plumbing (relative rules, the toolbar anchor) stays in the activity where the terminal's
 * layout is known, and this class is testable against a plain FrameLayout.
 *
 * The container doubles as the scrim: it spans the screen, is dimmed, and closes the panel when tapped. The
 * sheet is its child, at the width the caller resolved.
 */
class SessionListPanelController(
    private val context: Context,
    private val container: FrameLayout,
    /** Which edge the sheet is anchored to; decides the slide direction and the dismiss sign. */
    private val side: PanelSide = PanelSide.LEFT,
    /**
     * The sheet's width in px, resolved by the caller.
     *
     * Passed in rather than measured here because the container is now the full-width scrim, so the sheet
     * cannot infer its own width from its parent. Zero means "not laid out yet", which the slide treats as
     * nothing to animate.
     */
    private val panelWidthPx: Int = 0,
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
         * The same width the assistant uses on the other side, for the same reason: the system claims the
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
        /** The user tapped the row at [index] (zero-based). */
        fun onSessionClicked(index: Int)

        /** A button in an expanded row was pressed. */
        fun onRowAction(action: SessionRowAction, sessionId: String)

        /** A button in the expanded header overflow was pressed. */
        fun onPanelAction(action: SessionPanelAction)

        /** The footer's primary button. */
        fun onNewSessionRequested()

        /** The rows to show, rebuilt on every refresh. */
        fun rows(): List<SessionRow>

        /** The header title, which tracks the session count. */
        fun title(): String

        /**
         * Whether the hint line should still be shown.
         *
         * The hint advertises the inline controls, and it stops being true the first time the user uses one.
         */
        fun isFirstOpen(): Boolean

        /** Records that the panel has been used, retiring the hint. */
        fun markUsed()
    }

    var listener: Listener? = null

    private val panel: SessionListPanelView = SessionListPanelView(context, side)

    private var visible = false

    /** When the panel was last shown; drives the dismiss cooldown. */
    private var openedAtMs = 0L

    /**
     * The dim behind the sheet, animated by alpha.
     *
     * Its opacity comes from the `panel_scrim` colour rather than a constant here, because the two themes
     * want different values: the light panel's surface is near-white, so the same alpha reads far stronger
     * against it than against the dark one.
     *
     * Light in both cases on purpose. The list is opened to look at the terminal it covers — which session
     * is printing, where a switch lands — and a scrim dark enough to focus attention on the panel would
     * defeat the reason this is a panel and not a dialog. Its job is to say "tap here to close", not to dim
     * the work.
     */
    private val scrim = ColorDrawable(ContextCompat.getColor(context, R.color.panel_scrim))

    /** The scrim's opaque alpha, captured before any animation has touched it. */
    private val fullScrimAlpha: Int = scrim.alpha

    init {
        panel.onSessionClick = { index -> used { listener?.onSessionClicked(index) } }
        panel.onRowAction = { action, id -> used { listener?.onRowAction(action, id) } }
        panel.onPanelAction = { action -> used { listener?.onPanelAction(action) } }
        panel.onNewSession = { used { listener?.onNewSessionRequested() } }
        panel.onClose = { hide() }
        panel.canDismiss = { SystemClock.elapsedRealtime() - openedAtMs >= DISMISS_ARM_DELAY_MS }
        panel.onDismissRequest = { hide() }

        // Start clear, so a hidden container cannot dim anything and the fade has a defined floor to rise
        // from. The colour's own alpha stays on the drawable as the ceiling; `fullScrimAlpha` captured it
        // above, before this line touched it.
        scrim.alpha = 0
        container.background = scrim
        // A tap on the dimmed area beside the sheet means "get out of the way". The container is full width
        // precisely so it can see that tap; a container cut to the sheet's width would leave the dim dead.
        container.setOnClickListener { if (visible) hide() }

        container.addView(
            panel,
            FrameLayout.LayoutParams(
                panelWidthPx,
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
     * list that opens stale is worse than one that opens a frame late. Anything left expanded from a
     * previous visit is collapsed, so the panel never opens in a state the user did not ask for.
     */
    fun show() {
        refresh()
        panel.collapseAll()
        container.visibility = View.VISIBLE
        panel.visibility = View.VISIBLE
        visible = true
        openedAtMs = SystemClock.elapsedRealtime()

        // Slide the sheet, not the container: the container spans the screen, so moving it would move the
        // scrim with it and the whole screen would slide instead of the panel.
        val travel = slideDistance() * side.dismissDirection()
        panel.animate().cancel()
        panel.translationX = travel
        panel.alpha = 0.7f
        panel.animate()
            .translationX(0f)
            .alpha(1f)
            .setDuration(ANIMATION_MS)
            .setInterpolator(DecelerateInterpolator())
            .start()
        animateScrim(show = true)
    }

    /** Hides the panel, sliding it back out the way it came. */
    fun hide() {
        visible = false
        // An open strip is part of the panel's state, not the session's, so it does not survive a visit.
        panel.collapseAll()
        val onHidden = {
            // Only collapse if nothing re-opened the panel mid-animation.
            if (!visible) {
                panel.visibility = View.GONE
                container.visibility = View.GONE
                panel.alpha = 1f
                panel.translationX = 0f
                scrim.alpha = 0
            }
        }
        val travel = slideDistance()
        if (travel == 0f) {
            onHidden()
            return
        }
        panel.animate().cancel()
        panel.animate()
            .translationX(travel * side.dismissDirection())
            .alpha(0.7f)
            .setDuration(ANIMATION_MS)
            .setInterpolator(AccelerateInterpolator())
            .withEndAction(onHidden)
            .start()
        animateScrim(show = false)
    }

    /** Rebinds rows, title and hint. Safe to call while hidden, and cheap enough to call often. */
    fun refresh() {
        val listener = this.listener ?: return
        panel.submit(listener.rows())
        panel.setTitle(listener.title())
        panel.setHintVisible(listener.isFirstOpen())
    }

    /** Releases the panel from its container. The caller removes the container itself. */
    fun dispose() {
        container.removeView(panel)
        container.background = null
        container.setOnClickListener(null)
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

    /**
     * The distance the sheet slides.
     *
     * Its laid-out width when there is one, otherwise the width the caller asked for: [show] runs before the
     * first layout on a cold start, and falling back to zero there would mean no animation at all.
     */
    private fun slideDistance(): Float =
        (panel.width.takeIf { it > 0 } ?: panelWidthPx).toFloat()

    /**
     * Runs [action] and retires the hint.
     *
     * Every interaction counts, not just the first: the point of the hint is that the user has now seen the
     * controls work, and any of them proves it.
     */
    private inline fun used(action: () -> Unit) {
        action()
        listener?.markUsed()
        panel.setHintVisible(false)
    }

    /** Fades the dim in or out, between transparent and the colour's own alpha. */
    private fun animateScrim(show: Boolean) {
        val target = if (show) fullScrimAlpha else 0
        ValueAnimator.ofInt(scrim.alpha, target).apply {
            duration = ANIMATION_MS
            addUpdateListener { scrim.alpha = it.animatedValue as Int }
            start()
        }
    }

    private fun density(): Float = context.resources.displayMetrics.density
}
