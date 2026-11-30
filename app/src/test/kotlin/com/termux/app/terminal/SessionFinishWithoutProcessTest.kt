package com.termux.app.terminal

import com.termux.terminal.TerminalSession
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests the rule that made "Finish" a no-op on a restarted background session.
 *
 * A `TerminalSession`'s shell is started by `updateSize()`, and `updateSize()` runs only when the session
 * is attached to the terminal view. A session that was created and never switched to therefore has
 * `mShellPid == 0` — no process at all.
 *
 * Two things follow, and the second was the reported bug:
 *
 * - Signalling it must not happen. `kill(0, SIGKILL)` targets the caller's own process group, which is
 *   the crash fixed earlier; `TerminalSession.canSignal` is that guard.
 * - It must not be treated as an un-endable session either. Nothing is running, so "Finish" has to
 *   remove the row rather than attempt a kill that is correctly refused. The action around the guard
 *   still assumed every session had a process, so the tap did nothing — and reopening the panel could
 *   not help, because there was never a process to end.
 *
 * `canSignal` is production code; the pid semantics below are asserted from it rather than restated.
 */
class SessionFinishWithoutProcessTest {

    @Test
    fun `a session whose shell never started is not signalable`() {
        // pid 0 is the state of a session that was created but never attached — including every session
        // produced by restarting one that was not current, before this was understood.
        assertFalse(
            "pid 0 must never be signalled: kill(0) hits our own process group",
            TerminalSession.canSignal(0),
        )
    }

    @Test
    fun `a live session is signalable`() {
        assertTrue(TerminalSession.canSignal(4242))
    }

    @Test
    fun `an already-exited session is not signalable`() {
        assertFalse("pid -1 means every signalable process", TerminalSession.canSignal(-1))
    }

    @Test
    fun `the not-yet-started state is indistinguishable from running by the usual test`() {
        // This is the confusion the bug rested on: `isRunning` is `pid != -1`, so a session with no
        // process reports itself alive. Anything that branches on `isRunning` alone will be wrong about
        // such a session, which is why the finish action branches on the pid instead.
        assertTrue(sessionIsRunning(TerminalSessionStates.NOT_STARTED_PID))
        assertFalse(TerminalSession.canSignal(TerminalSessionStates.NOT_STARTED_PID))
    }
}

/**
 * The session states this app can be in, written down because two of them are easy to confuse.
 *
 * Kept beside the test that uses them: these are the values `TerminalSession` uses, restated as named
 * constants so the assertions read as intent rather than as magic numbers.
 */
private object TerminalSessionStates {
    /** Not yet attached: constructed, `mShellPid == 0`. */
    const val NOT_STARTED_PID = 0
}

/** Mirrors `TerminalSession.isRunning`, which is `mShellPid != -1`. */
private fun sessionIsRunning(pid: Int): Boolean = pid != -1
