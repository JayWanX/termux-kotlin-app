package com.termux.app.terminal

import android.content.Context
import com.termux.R

/** A button inside a session row. */
enum class SessionRowAction {
    /** Restart the session's shell. */
    REFRESH,

    /** Rename the session. */
    RENAME,

    /** End the session. */
    FINISH,

    /** Drop a dead session from the list. */
    CLOSE,
}

/**
 * Which actions a row offers.
 *
 * Refresh and rename are always possible. The destructive pair depends on what the session is: a live
 * shell is *finished* (its process is killed), a dead one is merely *closed* (there is no process left),
 * and the single remaining session has nothing to be closed relative to, so it only offers finishing —
 * which the panel drains back to a fresh shell rather than leaving an empty screen.
 *
 * Pure and free of Android types, so the rules are testable without a view.
 */
fun rowActionsFor(row: SessionRow, isOnlySession: Boolean = false): List<SessionRowAction> = buildList {
    add(SessionRowAction.REFRESH)
    add(SessionRowAction.RENAME)
    if (row.isDead) {
        // Nothing left to finish; the row can only be removed, and only when it is not the last one.
        if (!isOnlySession) add(SessionRowAction.CLOSE)
    } else {
        add(SessionRowAction.FINISH)
    }
}

/** Labels, resolved from the panel's own context so they follow the app's language. */
object SessionListLabels {

    fun rowAction(context: Context, action: SessionRowAction): String = context.getString(
        when (action) {
            SessionRowAction.REFRESH -> R.string.action_row_refresh
            SessionRowAction.RENAME -> R.string.action_row_rename
            SessionRowAction.FINISH -> R.string.action_row_finish
            SessionRowAction.CLOSE -> R.string.action_row_close
        }
    )
}
