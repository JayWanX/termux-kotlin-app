package com.termux.app.terminal

/**
 * The list arithmetic behind a session restart.
 *
 * Extracted from [com.termux.app.TermuxService] so it can be tested without a real shell process:
 * `TermuxSession` is only constructible by executing one, and the operations here are the part that was
 * wrong — "restart" both grew the list and renumbered the rows below the one it touched.
 *
 * Generic and free of Android types on purpose. Nothing here is specific to terminals; it is the index
 * handling that has to be right.
 */
object SessionListOps {

    /**
     * Removes the entry at [index].
     *
     * Returns null when [index] is out of range rather than throwing, because the caller is a UI action
     * whose row may have been stale by the time it was tapped.
     */
    fun <T> removeAt(items: MutableList<T>, index: Int): T? {
        if (index < 0 || index >= items.size) return null
        return items.removeAt(index)
    }

    /**
     * Moves [item] to [index], keeping the list the same length.
     *
     * This is what puts a restarted session back where its predecessor was. Appending and leaving it
     * there renumbers every row below, so a restart visibly shuffles a list the user was just reading.
     *
     * A no-op when the item is already in place, and when it is not in the list at all.
     */
    fun <T> moveTo(items: MutableList<T>, item: T, index: Int) {
        val from = items.indexOf(item)
        if (from < 0) return
        val target = index.coerceIn(0, items.size - 1)
        if (from == target) return
        items.removeAt(from)
        items.add(target, item)
    }
}
