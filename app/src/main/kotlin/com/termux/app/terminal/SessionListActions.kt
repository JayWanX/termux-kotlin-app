package com.termux.app.terminal

import android.content.Context
import com.termux.R

/** A button inside a session row: refresh or close. */
enum class SessionRowAction {
    /** Restart the session's shell. */
    REFRESH,

    /** End the session. */
    CLOSE,
}

/** Which actions a row offers. Every row shows refresh and close directly, no inline menu. */
fun rowActionsFor(row: SessionRow): List<SessionRowAction> = listOf(
    SessionRowAction.REFRESH,
    SessionRowAction.CLOSE,
)

/** Labels, resolved from the panel's own context so they follow the app's language and theme. */
object SessionListLabels {

    fun rowAction(context: Context, action: SessionRowAction): String = when (action) {
        SessionRowAction.REFRESH -> context.getString(R.string.action_row_refresh)
        SessionRowAction.CLOSE -> context.getString(R.string.action_row_close)
    }
}
