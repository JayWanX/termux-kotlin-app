package com.termux.app.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for which actions a row offers.
 *
 * Every row shows refresh and close directly — no inline expansion, no overflow popup, no conditions.
 * This is pure and testable without a view.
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
    fun `every row offers refresh and close`() {
        assertEquals(
            listOf(SessionRowAction.REFRESH, SessionRowAction.CLOSE),
            rowActionsFor(row()),
        )
        assertEquals(
            listOf(SessionRowAction.REFRESH, SessionRowAction.CLOSE),
            rowActionsFor(row(isCurrent = true)),
        )
        assertEquals(
            listOf(SessionRowAction.REFRESH, SessionRowAction.CLOSE),
            rowActionsFor(row(isRunning = true)),
        )
        assertEquals(
            listOf(SessionRowAction.REFRESH, SessionRowAction.CLOSE),
            rowActionsFor(row(isError = true)),
        )
    }

    @Test
    fun `a row never offers more than two actions`() {
        assertTrue(rowActionsFor(row()).size <= 2)
        assertTrue(rowActionsFor(row(isError = true)).size <= 2)
    }
}
