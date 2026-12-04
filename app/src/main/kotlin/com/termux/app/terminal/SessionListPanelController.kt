package com.termux.app.terminal

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import com.termux.shared.theme.TermuxUiColorScheme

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
    /**
     * Resolves the palette from the colours the terminal is currently rendering with.
     *
     * A lambda rather than a value because the terminal's colours change while the panel exists: setting
     * a theme, or a program issuing OSC 4, both repaint the terminal under an open panel.
     */
    private val paletteProvider: () -> TermuxUiColorScheme.Scheme = { TerminalPalette.fallback },
) {

    companion object {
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
         * Wider than the assistant's old value on purpose. The system reserves roughly the outermost
         * 20dp for Back, so the usable part of the zone begins inside that; 56dp meant most of the
         * reachable band was eaten and the panel was fiddly to pull out. 88dp leaves a comfortable
         * thumb-sized strip after the system's share is taken.
         */
        const val EDGE_ZONE_DP = 88f

        /**
         * Horizontal travel that counts as a deliberate open.
         *
         * Lowered together with the wider zone. A short flick from the edge is what people actually
         * do; 18dp required a deliberate drag, and a gesture that is hard to trigger reads as broken
         * rather than as strict.
         */
        const val OPEN_THRESHOLD_DP = 10f

        /** Vertical travel still tolerated during an open drag. */
        const val MAX_DRIFT_DP = 40f

        /** The vertical drift must stay below this fraction of the horizontal travel. */
        const val MAX_VERTICAL_TO_HORIZONTAL = 0.8f
    }

    /** What the panel can ask of the session client. */
    interface Listener {
        /** The user tapped the row at [index] (zero-based). */
        fun onSessionClicked(index: Int)

        /** A row action was pressed. */
        fun onRowAction(sessionId: String, action: SessionRowAction)

        /** The footer's primary button. */
        fun onNewSessionRequested()

        /**
         * Opens the settings screen.
         *
         * Part of the listener rather than left to the activity because the panel is the only chrome
         * control that stays reachable when the terminal toolbar is switched off, and the toolbar switch
         * itself lives behind settings. Without this the switch could strand a user with no way back.
         */
        fun onOpenSettingsRequested()

        /** The rows to show, rebuilt on every refresh. */
        fun rows(): List<SessionRow>

        /** The header title, which tracks the session count. */
        fun title(): String

        /**
         * Whether another session may be created.
         *
         * Asked on every refresh rather than pushed once, because the limit is reachable and leaveable
         * while the panel is open: closing a row frees a slot, and creating one fills it.
         */
        fun canCreateSession(): Boolean = true
    }

    var listener: Listener? = null

    private val panel: SessionListPanelView =
        SessionListPanelView(context, side, paletteProvider())

    private var visible = false

    /** When the panel was last shown; drives the dismiss cooldown. */
    private var openedAtMs = 0L

    /**
     * The dim behind the sheet, animated by alpha.
     *
     * Derived from the palette rather than read from a resource, so a light terminal gets a light wash:
     * `#66000000` over a white terminal is a visible grey film, not a hint.
     *
     * Light in both cases on purpose. The list is opened to look at the terminal it covers — which session
     * is printing, where a switch lands — and a scrim dark enough to focus attention on the panel would
     * defeat the reason this is a panel and not a dialog. Its job is to say "tap here to close", not to dim
     * the work.
     */
    private val scrim = ColorDrawable(TerminalPalette.scrim(paletteProvider()))

    /** The scrim's opaque alpha, captured before any animation has touched it. */
    private var fullScrimAlpha: Int = scrim.alpha

    init {
        panel.onSessionClick = { index -> listener?.onSessionClicked(index) }
        panel.onRowAction = { id, action -> listener?.onRowAction(id, action) }
        panel.onNewSession = { listener?.onNewSessionRequested() }
        panel.onOpenSettings = { listener?.onOpenSettingsRequested() }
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
     * list that opens stale is worse than one that opens a frame late.
     */
    fun show(dragProgressPx: Float = 0f) {
        refresh()
        container.visibility = View.VISIBLE
        panel.visibility = View.VISIBLE
        visible = true
        openedAtMs = SystemClock.elapsedRealtime()

        // Slide the sheet, not the container: the container spans the screen, so moving it would move the
        // scrim with it and the whole screen would slide instead of the panel.
        //
        // The reveal starts from wherever the opening drag left the panel, so the animation finishes the
        // distance the finger had already covered instead of replaying the whole slide. Snapping back to
        // the edge first was what made a fast swipe look like the panel jumped away and slid in again.
        val travel = slideDistance() * side.dismissDirection()
        val startX = if (dragProgressPx > 0f) {
            travel + PanelAnimation.revealStartOffset(travel, dragProgressPx) * side.dismissDirection()
        } else {
            travel
        }
        PanelAnimation.slide(
            view = panel,
            fromX = startX,
            toX = 0f,
            fromAlpha = if (dragProgressPx > 0f) 1f else 0.85f,
            toAlpha = 1f,
            reveal = true,
        )
        animateScrim(show = true)
    }

    /** Hides the panel, sliding it back out the way it came. */
    fun hide() {
        visible = false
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
        PanelAnimation.slide(
            view = panel,
            fromX = panel.translationX,
            toX = travel * side.dismissDirection(),
            fromAlpha = panel.alpha,
            toAlpha = 0.9f,
            reveal = false,
            onEnd = onHidden,
        )
        animateScrim(show = false)
    }

    /**
     * Rebinds rows and title, and re-reads the palette.
     *
     * The palette is re-read here rather than cached at construction because the terminal's colours
     * can change while the panel is closed — the user picks a theme in Settings, or a program issues
     * OSC 4 — and a panel that reopened in the old colours would look like the setting did not apply.
     */
    /**
     * Rebuilds the panel from the listener.
     *
     * @param keepExpandedFor the id of a row that has been replaced by a new session at the same
     *   position. A restart produces a fresh terminal whose handle differs from the row that was
     *   expanded, so without this the actions for that row collapsed and could no longer be reached
     *   until the panel was closed and reopened.
     */
    fun refresh(keepExpandedFor: String? = null) {
        applyPalette()
        val listener = this.listener ?: return
        panel.submit(listener.rows(), keepExpandedFor)
        panel.setTitle(listener.title())
        // Set after the rows, because the answer depends on how many of them there are.
        panel.canCreateSession = listener.canCreateSession()
    }

    /** Re-reads the terminal's colours and repaints the sheet. */
    fun applyPalette() {
        val palette = paletteProvider()
        panel.setPalette(palette)
        scrim.color = TerminalPalette.scrim(palette)
        fullScrimAlpha = scrim.alpha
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

    /** Fades the dim in or out, between transparent and the palette's own alpha. */
    private fun animateScrim(show: Boolean) {
        val target = if (show) fullScrimAlpha else 0
        ValueAnimator.ofInt(scrim.alpha, target).apply {
            duration = PanelAnimation.SCRIM_DURATION_MS
            // Same curve as the sheet, so the dim does not arrive before the panel it belongs to.
            interpolator = if (show) PanelAnimation.REVEAL else PanelAnimation.DISMISS
            addUpdateListener { scrim.alpha = it.animatedValue as Int }
            start()
        }
    }

    private fun density(): Float = context.resources.displayMetrics.density
}
