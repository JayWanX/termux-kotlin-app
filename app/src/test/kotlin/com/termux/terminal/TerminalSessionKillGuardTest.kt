package com.termux.terminal

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for [TerminalSession.canSignal].
 *
 * This exists because of a crash rather than a cosmetic bug. A `TerminalSession` is constructed before
 * its process exists — `mShellPid` is 0 until `updateSize()` starts it — while `isRunning` is
 * `mShellPid != -1`, so a not-yet-started session reports itself alive.
 *
 * `finishIfRunning()` then called `Os.kill(mShellPid, SIGKILL)` with that 0, and **pid 0 means "the
 * caller's process group"** to `kill(2)`: the signal went to the app and every session it owned. That is
 * what a second quick tap on "restart" did — the first tap left a replacement whose process had not
 * started, and the second tap asked that session to finish.
 *
 * Tested through the real predicate rather than a copy of it, so the guard cannot drift away from the
 * test that is supposed to protect it. A negative pid is rejected for the same reason: `kill(-N)` targets
 * the process group N.
 */
class TerminalSessionKillGuardTest {

    @Test
    fun `pid zero is never signalable`() {
        // The crash itself: a session in the window between construction and updateSize().
        assertFalse("kill(0) targets our own process group", TerminalSession.canSignal(0))
    }

    @Test
    fun `the dead sentinel is not signalable`() {
        // cleanupResources sets -1; kill(-1) means "every process we may signal".
        assertFalse(TerminalSession.canSignal(-1))
    }

    @Test
    fun `arbitrary negative pids are not signalable`() {
        listOf(-2, -42, Int.MIN_VALUE).forEach { pid ->
            assertFalse("kill($pid) targets a process group", TerminalSession.canSignal(pid))
        }
    }

    @Test
    fun `a real pid is signalable`() {
        assertTrue(TerminalSession.canSignal(1))
        assertTrue(TerminalSession.canSignal(4242))
    }

    @Test
    fun `the largest pid is signalable`() {
        // Guards against an off-by-one written as `pid < something`.
        assertTrue(TerminalSession.canSignal(Int.MAX_VALUE))
    }
}
