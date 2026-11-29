package com.termux.app.terminal

/**
 * Which screen edge a side panel attaches to.
 *
 * The session list and the assistant are the same kind of thing — a sheet that slides in over the
 * terminal and leaves the rest of it visible — so they share the show/hide mechanics and the gesture
 * rules. Only the edge differs, and getting it wrong is not cosmetic: a panel anchored to the wrong side
 * slides in from where the user is not reaching, and a dismiss gesture tuned for one edge closes the
 * other panel on the way past it.
 */
enum class PanelSide {
    LEFT,
    RIGHT;

    /** The direction a dismiss drag travels, i.e. the way the panel leaves by. */
    fun dismissDirection(): Float = if (this == LEFT) -1f else 1f
}

/**
 * How wide the session list panel should be.
 *
 * The same shape of rule as the assistant's [com.termux.app.ai.PanelMetrics], with its own constants: a
 * session row is a name, a status line and a working directory, so the panel wants more width than the
 * assistant's, and the floor matters more because an elided path is unreadable.
 */
object SessionPanelMetrics {

    /** Share of the screen width the panel targets. */
    const val WIDTH_FRACTION = 0.42f

    /**
     * Upper bound on the floor, as a share of the screen width.
     *
     * The same trap as the assistant's: on a high-density phone a fixed dp floor resolves to most of the
     * width, and the "side panel" becomes a full cover with no terminal left to see beside it.
     */
    const val FLOOR_FRACTION = 0.40f

    /**
     * The floor in dp, before [FLOOR_FRACTION] clamps it.
     *
     * 260 rather than the 240 a name-and-status list needs: a row now carries an inline action strip with
     * two buttons, and below this width they wrap or truncate into unreadability.
     */
    const val FLOOR_DP = 260

    /** The ceiling in dp, so the panel stays a side sheet on tablets. */
    const val CEILING_DP = 420

    fun widthPx(screenWidthPx: Int, density: Float): Int {
        if (screenWidthPx <= 0) return 0
        val target = (screenWidthPx * WIDTH_FRACTION).toInt()
        val floor = minOf((FLOOR_DP * density).toInt(), (screenWidthPx * FLOOR_FRACTION).toInt())
        val ceiling = minOf((CEILING_DP * density).toInt(), screenWidthPx)
        return maxOf(target, floor).coerceAtMost(ceiling)
    }
}
