package com.termux.app.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for which actions a row offers.
 *
 * The actions are revealed one row at a time, but *which* ones exist is a rule about the session and
 * is worth pinning separately: a dead session has no process to finish, and the last session cannot be
 * removed without emptying the panel.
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
    fun `a live row offers restart, rename and finish`() {
        assertEquals(
            listOf(SessionRowAction.REFRESH, SessionRowAction.RENAME, SessionRowAction.FINISH),
            rowActionsFor(row()),
        )
        assertEquals(
            listOf(SessionRowAction.REFRESH, SessionRowAction.RENAME, SessionRowAction.FINISH),
            rowActionsFor(row(isCurrent = true)),
        )
        assertEquals(
            listOf(SessionRowAction.REFRESH, SessionRowAction.RENAME, SessionRowAction.FINISH),
            rowActionsFor(row(isRunning = true)),
        )
    }

    @Test
    fun `a dead row offers remove instead of finish`() {
        val actions = rowActionsFor(row(isError = true))
        assertEquals(
            listOf(SessionRowAction.REFRESH, SessionRowAction.RENAME, SessionRowAction.CLOSE),
            actions,
        )
        assertFalse("a dead session has no process to finish", SessionRowAction.FINISH in actions)
    }

    @Test
    fun `the only session cannot be removed`() {
        val actions = rowActionsFor(row(isError = true), isOnlySession = true)
        assertFalse(
            "closing the last session would leave the panel empty",
            SessionRowAction.CLOSE in actions,
        )
        // Restart and rename still apply: they do not depend on there being another row.
        assertEquals(listOf(SessionRowAction.REFRESH, SessionRowAction.RENAME), actions)
    }

    @Test
    fun `every row offers rename`() {
        assertTrue(SessionRowAction.RENAME in rowActionsFor(row()))
        assertTrue(SessionRowAction.RENAME in rowActionsFor(row(isError = true)))
    }
}
