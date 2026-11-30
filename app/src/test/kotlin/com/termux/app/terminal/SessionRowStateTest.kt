package com.termux.app.terminal

import com.termux.shared.terminal.SessionInfo
import com.termux.shared.terminal.TerminalState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for the row model's state fidelity.
 *
 * Every assertion here is about a row agreeing with reality. The panel is the only place all sessions
 * are visible at once, so a row that draws the wrong state is worse than no row: it says a build has
 * finished when it is still running, or that a dead shell is fine.
 */
class SessionRowStateTest {

    private fun info(
        id: String = "h1",
        name: String = "main",
        isRunning: Boolean = true,
        exitStatus: Int? = null,
        state: TerminalState = TerminalState.Idle(1000L),
    ) = SessionInfo(
        id = id,
        title = "",
        pid = 42,
        isRunning = isRunning,
        exitStatus = exitStatus,
        cwd = null,
        isAltBuffer = false,
        state = state,
    )

    private fun row(state: TerminalState, isRunning: Boolean = true, exitStatus: Int? = null): SessionRow =
        SessionRowBuilder.build(
            listOf(info(isRunning = isRunning, exitStatus = exitStatus, state = state)),
            names = listOf("main"),
            currentIndex = -1,
        ).single()

    @Test
    fun `a busy session is drawn as running`() {
        val busy = row(TerminalState.Busy(sinceMs = 100L, lastOutputAtMs = 200L))
        assertTrue("a session that is executing must look active", busy.isRunning)
        assertFalse(busy.isError)
    }

    @Test
    fun `a session idle at a prompt is not drawn as running`() {
        val idle = row(TerminalState.Idle(5000L))
        assertFalse(idle.isRunning)
        assertFalse(idle.isError)
    }

    @Test
    fun `a session whose shell exited is drawn as dead whatever the state says it is busy with`() {
        // The two fields come from different places — `isRunning` from the process, the state from the
        // sampler — and a shell that exited between samples can be reported as both. The process is
        // the fact; a row that shows a spinner for a dead shell is worse than one that shows nothing.
        val dead = row(TerminalState.Busy(0L, 0L), isRunning = false, exitStatus = 1)
        assertTrue("a shell that is gone must show as dead", dead.isError)
        assertFalse(dead.isRunning)
    }

    @Test
    fun `a dead session reports its exit status`() {
        val dead = row(TerminalState.Dead(130), isRunning = false, exitStatus = 130)
        assertTrue(dead.isError)
        assertTrue("the exit code must be visible: ${dead.statusLabel}", dead.statusLabel.contains("130"))
    }

    @Test
    fun `no state is drawn as both running and dead`() {
        // The two flags drive two different decorations on the row (a dot and a rule colour), so both
        // being set draws a row that contradicts itself.
        listOf(
            TerminalState.Busy(1L, 2L) to true,
            TerminalState.Idle(9L) to true,
            TerminalState.Dead(0) to false,
            TerminalState.NoSession to false,
        ).forEach { (state, running) ->
            val built = row(state, isRunning = running)
            assertFalse("$state is both running and dead", built.isRunning && built.isError)
        }
    }

    @Test
    fun `a full-screen program is still shown as its own state`() {
        // Not folded into "running": a vim session at a prompt is idle, and marking it busy would light
        // up a row the user is not waiting on.
        val built = SessionRowBuilder.build(
            listOf(
                SessionInfo(
                    id = "h1",
                    title = "vim",
                    pid = 1,
                    isRunning = true,
                    exitStatus = null,
                    cwd = null,
                    isAltBuffer = true,
                    state = TerminalState.Idle(800L),
                ),
            ),
            names = listOf("edit"),
            currentIndex = 0,
        ).single()
        assertFalse(built.isRunning)
        assertTrue("the full-screen marker must survive: ${built.statusText}", built.statusText.contains("fullscreen"))
    }

    @Test
    fun `two sessions in different states produce different rows`() {
        // Guards against a builder that resolves every row from one global state: that would make every
        // row look identical, which is what a static screenshot cannot distinguish from correct.
        val rows = SessionRowBuilder.build(
            listOf(
                info(id = "a", state = TerminalState.Busy(0L, 0L)),
                info(id = "b", state = TerminalState.Idle(9000L)),
                info(id = "c", isRunning = false, exitStatus = 2, state = TerminalState.Dead(2)),
            ),
            names = listOf("build", "shell", "gone"),
            currentIndex = -1,
        )
        assertTrue(rows[0].isRunning)
        assertFalse(rows[1].isRunning)
        assertTrue(rows[2].isError)
        assertNotEquals(rows[0].statusLabel, rows[1].statusLabel)
    }

    @Test
    fun `the row id is what identifies a session, not its position`() {
        val rows = SessionRowBuilder.build(
            listOf(info(id = "first"), info(id = "second")),
            names = listOf("a", "b"),
            currentIndex = -1,
        )
        assertEquals("first", rows[0].id)
        assertEquals("second", rows[1].id)
    }
}
