package com.termux.shared.termux.settings.properties

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for the configurable session limit.
 *
 * Upstream Termux hardcodes `MAX_SESSIONS = 8` in the activity and offers no way to change it. That
 * number is a resource bound, not a protocol limit — each session is a shell process plus a scrollback
 * buffer — so it belongs in `termux.properties` with the rest of the tunables.
 *
 * The clamping rules are what these pin. A limit of 0 would leave the app unable to open its first
 * session, which is unrecoverable from inside the app: the user would need a file manager to edit the
 * properties file back. So an out-of-range value falls back to the default rather than being honoured.
 */
class MaxTerminalSessionsTest {

    private fun parse(value: String?): Int =
        TermuxSharedProperties.getMaxTerminalSessionsInternalPropertyValueFromValue(value)

    @Test
    fun `the default is higher than the old hardcoded limit`() {
        // 8 was the constant this replaced. A default that did not actually change anything would make
        // the setting pointless for everyone who never opens the file.
        assertTrue(
            "default should raise the old limit of 8, was ${TermuxPropertyConstants.DEFAULT_IVALUE_MAX_TERMINAL_SESSIONS}",
            TermuxPropertyConstants.DEFAULT_IVALUE_MAX_TERMINAL_SESSIONS > 8,
        )
    }

    @Test
    fun `an unset value uses the default`() {
        assertEquals(
            TermuxPropertyConstants.DEFAULT_IVALUE_MAX_TERMINAL_SESSIONS,
            parse(null),
        )
    }

    @Test
    fun `a valid value is honoured`() {
        assertEquals(12, parse("12"))
        assertEquals(1, parse("1"))
        assertEquals(99, parse("99"))
    }

    @Test
    fun `zero falls back rather than leaving the app unable to open a session`() {
        // The dangerous case: honouring 0 makes the app refuse to start its first shell, and the only
        // way back is editing the properties file outside the app.
        assertEquals(TermuxPropertyConstants.DEFAULT_IVALUE_MAX_TERMINAL_SESSIONS, parse("0"))
    }

    @Test
    fun `a negative value falls back`() {
        assertEquals(TermuxPropertyConstants.DEFAULT_IVALUE_MAX_TERMINAL_SESSIONS, parse("-5"))
    }

    @Test
    fun `an absurdly large value falls back`() {
        // Not clamped to the maximum: accepting 10000 would mean the ceiling was not a ceiling.
        assertEquals(TermuxPropertyConstants.DEFAULT_IVALUE_MAX_TERMINAL_SESSIONS, parse("10000"))
    }

    @Test
    fun `a non-numeric value falls back`() {
        assertEquals(TermuxPropertyConstants.DEFAULT_IVALUE_MAX_TERMINAL_SESSIONS, parse("lots"))
    }

    @Test
    fun `the minimum is at least one`() {
        // Anything below 1 is unreachable by construction, so the declared minimum has to say so.
        assertEquals(1, TermuxPropertyConstants.IVALUE_MAX_TERMINAL_SESSIONS_MIN)
    }

    @Test
    fun `the ceiling is a real ceiling`() {
        // It exists because the resource cost is real; an "unlimited" session count is how a loop of
        // `termux-reload-settings` plus new sessions exhausts the device.
        assertTrue(TermuxPropertyConstants.IVALUE_MAX_TERMINAL_SESSIONS_MAX in 2..1000)
    }

    @Test
    fun `the default sits inside the allowed range`() {
        val value = TermuxPropertyConstants.DEFAULT_IVALUE_MAX_TERMINAL_SESSIONS
        assertTrue(
            "default $value must be within " +
                "${TermuxPropertyConstants.IVALUE_MAX_TERMINAL_SESSIONS_MIN}.." +
                "${TermuxPropertyConstants.IVALUE_MAX_TERMINAL_SESSIONS_MAX}",
            value >= TermuxPropertyConstants.IVALUE_MAX_TERMINAL_SESSIONS_MIN &&
                value <= TermuxPropertyConstants.IVALUE_MAX_TERMINAL_SESSIONS_MAX,
        )
    }
}
