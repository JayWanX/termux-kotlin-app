package com.termux.app.terminal

import android.content.Context
import com.termux.R

/**
 * What the session panel can ask the caller to do.
 *
 * Split by where the action lives, because that is the distinction the layout encodes: a row action acts on
 * one session, a panel action acts on the set. The design this replaces put both, plus two terminal-scoped
 * operations, in one flat "More" list — which is what made it read as a pile.
 */

/** A button inside an expanded row. */
enum class SessionRowAction {
    /** Name this session. */
    RENAME,

    /** Kill the shell, leaving the row so its output stays readable. */
    FINISH,

    /** Drop an already-dead session from the list. */
    REMOVE,
}

/** A button inside the header's overflow. */
enum class SessionPanelAction {
    /** Create a session from a saved template. */
    NEW_FROM_TEMPLATE,

    /** Kill every shell except the current one. */
    FINISH_OTHERS,

    /** Kill every shell. */
    FINISH_ALL,
}

/**
 * Which actions a row offers.
 *
 * Kept as a pure function of the row because this is where the design is decided, and it is the part worth
 * asserting: a dead session must not offer "finish" (there is nothing to finish) and a live one must not
 * offer "remove" (that would silently kill a shell the user is watching). Two at most, so the expansion is a
 * row of buttons rather than a second menu.
 *
 * [isOnlySession] withholds "remove" rather than letting it quit the app: dropping the last row empties the
 * list, and a terminal with no session has nothing left to show, so the activity finishes. That is the right
 * outcome for "finish" and a surprising one for a button labelled "remove".
 */
fun rowActionsFor(row: SessionRow, isOnlySession: Boolean = false): List<SessionRowAction> = when {
    row.isDead && isOnlySession -> listOf(SessionRowAction.RENAME)
    row.isDead -> listOf(SessionRowAction.RENAME, SessionRowAction.REMOVE)
    else -> listOf(SessionRowAction.RENAME, SessionRowAction.FINISH)
}

/**
 * Which panel-wide actions apply to a list of [sessionCount] sessions.
 *
 * Both bulk actions need more than one session: "finish others" with a single session kills nothing, and an
 * entry that does nothing when pressed is worse than no entry — it teaches the user that the menu lies. The
 * count is the only input, which is what lets the panel compute this without a service.
 */
fun panelActionsFor(sessionCount: Int): List<SessionPanelAction> = buildList {
    add(SessionPanelAction.NEW_FROM_TEMPLATE)
    if (sessionCount > 1) {
        add(SessionPanelAction.FINISH_OTHERS)
        add(SessionPanelAction.FINISH_ALL)
    }
}

/** Labels, resolved from the panel's own context so they follow the app's language and theme. */
object SessionListLabels {

    fun rowAction(context: Context, action: SessionRowAction): String = when (action) {
        SessionRowAction.RENAME -> context.getString(R.string.action_row_rename)
        SessionRowAction.FINISH -> context.getString(R.string.action_row_finish)
        SessionRowAction.REMOVE -> context.getString(R.string.action_row_remove)
    }

    fun panelAction(context: Context, action: SessionPanelAction): String = when (action) {
        SessionPanelAction.NEW_FROM_TEMPLATE -> context.getString(R.string.action_new_from_template)
        SessionPanelAction.FINISH_OTHERS -> context.getString(R.string.action_finish_other_sessions)
        SessionPanelAction.FINISH_ALL -> context.getString(R.string.action_finish_all_sessions)
    }
}
