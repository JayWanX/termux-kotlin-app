package com.termux.app.terminal

/**
 * Which part of the session panel is expanded.
 *
 * Extracted from the view because these are the panel's actual rules, and a view that needs a device (or
 * Robolectric) to be interrogated is a rule that does not get tested:
 *
 * - at most one thing is open, a row or the header, never both;
 * - an open row is identified by session id, so a refresh that inserts a session keeps it on the same
 *   session rather than on the same slot;
 * - a row whose session vanished clears the expansion instead of moving it.
 *
 * The view asks [isRowExpanded] / [isHeaderExpanded] while building and calls [toggleRow] / [toggleHeader]
 * from its buttons; it holds no expansion state of its own.
 */
class SessionPanelExpansion {

    /** The session whose actions are open, or null. */
    var rowId: String? = null
        private set

    /** Whether the panel-wide expansion is open. */
    var headerOpen: Boolean = false
        private set

    /** Nothing open, which is how the panel starts and how it is left after any action. */
    fun collapse() {
        rowId = null
        headerOpen = false
    }

    /** Opens [id]'s actions, or closes them if they were already the open ones. */
    fun toggleRow(id: String) {
        val opening = rowId != id
        rowId = if (opening) id else null
        headerOpen = false
    }

    /** Opens or closes the panel-wide expansion. */
    fun toggleHeader() {
        headerOpen = !headerOpen
        if (headerOpen) rowId = null
    }

    /** Whether [id]'s row should draw its expansion. */
    fun isRowExpanded(id: String): Boolean = rowId == id

    /** Whether the header expansion should draw. */
    fun isHeaderExpanded(): Boolean = headerOpen

    /**
     * Drops an expansion whose session is gone.
     *
     * Called on every rebind. Clearing rather than leaving it set matters: a stale id would re-appear when a
     * session with that name came back, expanding a row the user never opened.
     */
    fun prune(presentIds: Collection<String>) {
        if (rowId != null && rowId !in presentIds) rowId = null
    }

    /** True when there is nothing to close, so a caller can skip a rebind. */
    fun isEmpty(): Boolean = rowId == null && !headerOpen
}
