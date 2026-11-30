package com.termux.app.terminal

import android.view.View
import android.view.animation.Interpolator
import android.view.animation.PathInterpolator

/**
 * The motion shared by both side panels.
 *
 * One definition for the session list and the assistant: they are the same kind of object sliding over
 * the same surface, and two slightly different durations or curves read as two different UIs the moment
 * you open one after the other.
 *
 * The curves are the ones Material uses for sheets. They are not the stock Decelerate/Accelerate
 * interpolators, which are too abrupt at the start of a reveal: `PathInterpolator(0.2, 0, 0, 1)` leaves
 * the origin fast (the panel keeps the speed the finger gave it) and settles gently, which is what makes
 * a swipe feel like it threw the sheet rather than like the sheet started on its own. The dismiss curve
 * is the mirror: it leans forward slightly so the panel does not crawl off screen.
 */
object PanelAnimation {

    /**
     * Slide duration.
     *
     * Long enough to read as motion, short enough that the panel is usable immediately. Below ~150ms a
     * full-height slide looks like a cut; above ~250ms a second swipe arrives before the first has
     * finished, which is what makes a gesture feel laggy.
     */
    const val DURATION_MS = 200L

    /** The scrim fades over the same time as the sheet moves, so the screen dims with it rather than after. */
    const val SCRIM_DURATION_MS = DURATION_MS

    /** Reveal: fast off the finger, gentle landing. */
    val REVEAL: Interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)

    /** Dismiss: unhurried start, accelerating out of frame. */
    val DISMISS: Interpolator = PathInterpolator(0.4f, 0f, 1f, 1f)

    /**
     * Slides [view] from [fromX] to [toX] while fading [fromAlpha] to [toAlpha].
     *
     * A single entry point so the two panels cannot drift apart in duration or curve, and so the fade
     * and the slide always start and finish together — a panel that finished sliding while still
     * translucent looked like a rendering glitch.
     */
    fun slide(
        view: View,
        fromX: Float,
        toX: Float,
        fromAlpha: Float,
        toAlpha: Float,
        reveal: Boolean,
        onEnd: (() -> Unit)? = null,
    ) {
        view.animate().cancel()
        view.translationX = fromX
        view.alpha = fromAlpha
        view.animate()
            .translationX(toX)
            .alpha(toAlpha)
            .setDuration(DURATION_MS)
            .setInterpolator(if (reveal) REVEAL else DISMISS)
            .apply { if (onEnd != null) withEndAction(onEnd) }
            .start()
    }

    /**
     * How far a reveal should still travel, given how far the opening drag already moved.
     *
     * Starting the animation at the finger's own offset is what makes the sheet feel attached to the
     * gesture: the panel appears where the drag left it and finishes the remaining distance, instead of
     * snapping to the edge and replaying the whole slide the user just performed.
     *
     * @param travelPx the full distance the sheet slides.
     * @param draggedPx how far the opening drag travelled into the screen.
     */
    fun revealStartOffset(travelPx: Float, draggedPx: Float): Float {
        if (travelPx <= 0f) return 0f
        val covered = draggedPx.coerceIn(0f, travelPx)
        return travelPx - covered
    }
}
