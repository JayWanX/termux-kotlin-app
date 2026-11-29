package com.termux.app.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for which actions a row and the header offer.
 *
 * This is where the panel's design is decided, and it is pure, so the invariants that make the panel
 * legible can be asserted instead of eyeballed. The old "More" menu had five entries spanning three
 * different scopes, and nothing in the code said which entry belonged where.
 */
class SessionRowActionsTest {

    private fun row(
        id: String = "s1",
        isCurrent: Boolean = false,
        isRunning: Boolean = false,
        isError: Boolean = false,
    ) = SessionRow(
        id = id,
        index = 1,
        name = id,
        statusLabel = "idle",
        title = null,
        cwd = null,
        isCurrent = isCurrent,
        isRunning = isRunning,
        isError = isError,
    )

    @Test
    fun `a live session offers rename and finish`() {
        assertEquals(
            listOf(SessionRowAction.RENAME, SessionRowAction.FINISH),
            rowActionsFor(row()),
        )
    }

    @Test
    fun `a dead session offers remove, not finish`() {
        // Nothing is running, so "finish" would be an action that cannot do anything.
        val actions = rowActionsFor(row(isError = true))
        assertTrue(actions.contains(SessionRowAction.REMOVE))
        assertFalse(actions.contains(SessionRowAction.FINISH))
    }

    @Test
    fun `a live session never offers remove`() {
        // Removing a live session would silently kill a shell the user is watching.
        assertFalse(rowActionsFor(row(isRunning = true)).contains(SessionRowAction.REMOVE))
    }

    @Test
    fun `a row never offers more than two actions`() {
        // The expansion is a row of buttons, not a second menu. Three labels do not fit a 240dp panel.
        assertTrue(rowActionsFor(row()).size <= 2)
        assertTrue(rowActionsFor(row(isError = true)).size <= 2)
    }

    @Test
    fun `the last dead session offers no removal`() {
        // Dropping the only row leaves the app with nothing to show, so it finishes. That belongs on
        // "finish", not on a button labelled "remove".
        assertEquals(
            listOf(SessionRowAction.RENAME),
            rowActionsFor(row(isError = true), isOnlySession = true),
        )
    }

    @Test
    fun `the last live session still offers finishing`() {
        assertEquals(
            listOf(SessionRowAction.RENAME, SessionRowAction.FINISH),
            rowActionsFor(row(), isOnlySession = true),
        )
    }

    @Test
    fun `the current session is still manageable`() {
        // Excluding it would be wrong: finishing the current shell is a normal thing to want.
        assertEquals(
            listOf(SessionRowAction.RENAME, SessionRowAction.FINISH),
            rowActionsFor(row(isCurrent = true)),
        )
    }

    @Test
    fun `bulk actions appear only when there is more than one session`() {
        assertEquals(
            listOf(SessionPanelAction.NEW_FROM_TEMPLATE),
            panelActionsFor(sessionCount = 1),
        )
        assertEquals(
            listOf(
                SessionPanelAction.NEW_FROM_TEMPLATE,
                SessionPanelAction.FINISH_OTHERS,
                SessionPanelAction.FINISH_ALL,
            ),
            panelActionsFor(sessionCount = 2),
        )
    }

    @Test
    fun `a row's dead flag follows its error state`() {
        // The action table keys off isDead, so it must not drift from isError.
        assertTrue(row(isError = true).isDead)
        assertFalse(row(isRunning = true).isDead)
    }
}
