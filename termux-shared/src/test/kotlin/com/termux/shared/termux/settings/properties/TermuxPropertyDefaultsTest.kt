package com.termux.shared.termux.settings.properties

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the defaults of the boolean properties this app changes from upstream.
 *
 * The reason this needs a test at all is that the mechanism is easy to get wrong in a silent way:
 * [TermuxPropertyConstants.TERMUX_DEFAULT_FALSE_BOOLEAN_BEHAVIOUR_PROPERTIES_LIST] is consulted *before*
 * the true list, so listing a key in both leaves the old default in force with no error anywhere. These
 * assertions fail if a key drifts back.
 *
 * Only the two sets are checked, not the reader that consumes them: the ordering is the trap, and it is
 * visible right here.
 */
class TermuxPropertyDefaultsTest {

    @Test
    fun `the soft keyboard is hidden on startup by default`() {
        assertTrue(
            "hide-soft-keyboard-on-startup must default to true, so launching the app does not open " +
                "the keyboard over the terminal",
            TermuxPropertyConstants.TERMUX_DEFAULT_TRUE_BOOLEAN_BEHAVIOUR_PROPERTIES_LIST
                .contains(TermuxPropertyConstants.KEY_HIDE_SOFT_KEYBOARD_ON_STARTUP),
        )
    }

    @Test
    fun `the soft keyboard default does not also appear in the false list`() {
        // This is the ordering trap: the false list wins, so a duplicate would silently restore the
        // old behaviour while the test above still passed on the true list's membership.
        assertFalse(
            "hide-soft-keyboard-on-startup must not appear in the default-false list, which is " +
                "consulted first and would override the default-true entry",
            TermuxPropertyConstants.TERMUX_DEFAULT_FALSE_BOOLEAN_BEHAVIOUR_PROPERTIES_LIST
                .contains(TermuxPropertyConstants.KEY_HIDE_SOFT_KEYBOARD_ON_STARTUP),
        )
    }

    @Test
    fun `no property is listed in both default lists`() {
        val overlap = TermuxPropertyConstants.TERMUX_DEFAULT_TRUE_BOOLEAN_BEHAVIOUR_PROPERTIES_LIST
            .intersect(TermuxPropertyConstants.TERMUX_DEFAULT_FALSE_BOOLEAN_BEHAVIOUR_PROPERTIES_LIST)

        assertTrue(
            "A key in both lists is ambiguous and resolves to false, which is never what is meant: " +
                "overlap=$overlap",
            overlap.isEmpty(),
        )
    }

    @Test
    fun `the extra keys text keeps its capitalisation default`() {
        // Guarding the other entry in the list so a future edit cannot quietly drop it while adding
        // something else.
        assertTrue(
            TermuxPropertyConstants.TERMUX_DEFAULT_TRUE_BOOLEAN_BEHAVIOUR_PROPERTIES_LIST
                .contains(TermuxPropertyConstants.KEY_EXTRA_KEYS_TEXT_ALL_CAPS),
        )
    }
}
