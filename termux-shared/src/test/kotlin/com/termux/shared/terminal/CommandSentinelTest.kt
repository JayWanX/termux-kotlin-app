package com.termux.shared.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Tests for command completion detection.
 *
 * The status is written to a file rather than printed, and that is the property most of these cases pin:
 * the terminal output must stay free of any marker text. The shell shape (a group, not a subshell; no `&&`
 * before the status write) is pinned too, because getting either wrong breaks the exit status silently.
 */
class CommandSentinelTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun path(token: String = "t1") = CommandSentinel.statusPathFor(temp.root, token)

    // -------------------------------------------------------------- the script

    @Test
    fun `command runs in the current shell so state changes persist`() {
        val script = CommandSentinel.build("cd /data", "t1", path())
        assertTrue("must use a group, not a subshell", script.startsWith("{ cd /data"))
        assertTrue("must close the group", script.contains("}; printf"))
    }

    @Test
    fun `the status is written even when the command fails`() {
        val script = CommandSentinel.build("false", "t1", path())
        // The group must not be chained with && , otherwise a failing command would skip the status.
        assertFalse(script.contains("} && printf"))
        assertTrue(script.contains("} ; printf") || script.contains("}; printf"))
    }

    @Test
    fun `exit status is captured immediately after the group`() {
        val script = CommandSentinel.build("ls", "t1", path())
        assertTrue("expected \$? right after the group: $script", script.contains("$?"))
    }

    @Test
    fun `the status is redirected to a file rather than printed`() {
        // The whole point of the change: nothing is echoed to the terminal, so the user never sees a
        // marker line after every command the assistant runs.
        val script = CommandSentinel.build("ls", "t1", path())
        assertTrue("expected a redirect: $script", script.contains("> '"))
        assertFalse("must not print a marker to the screen: $script", script.contains("__TERMUX_CMD_DONE_"))
    }

    @Test
    fun `the status path is single quoted`() {
        // Quoted so a directory containing a space or a shell metacharacter cannot break the command.
        val script = CommandSentinel.build("ls", "t1", path())
        assertTrue(script.contains("'${path()}'"))
    }

    // ---------------------------------------------------------------- the file

    @Test
    fun `the status path is inside the given directory and carries the token`() {
        val statusPath = CommandSentinel.statusPathFor(temp.root, "abc-123")
        assertTrue(statusPath.startsWith(temp.root.absolutePath))
        assertTrue(File(statusPath).name.contains("abc-123"))
    }

    @Test
    fun `the token is sanitised against injection`() {
        val statusPath = CommandSentinel.statusPathFor(temp.root, "a'; rm -rf / #")
        val name = File(statusPath).name
        assertFalse(name.contains("'"))
        assertFalse(name.contains(";"))
        assertFalse(name.contains(" "))
        assertFalse(name.contains("#"))
    }

    @Test
    fun `an empty token falls back to a stable name`() {
        val statusPath = CommandSentinel.statusPathFor(temp.root, "!!!")
        assertEquals(CommandSentinel.FILE_PREFIX + "0", File(statusPath).name)
    }

    @Test
    fun `a written status is read back`() {
        File(path()).writeText("0")
        assertEquals(0, CommandSentinel.readExitStatus(temp.root, "t1"))
    }

    @Test
    fun `a non zero status is read back`() {
        File(path()).writeText("127")
        assertEquals(127, CommandSentinel.readExitStatus(temp.root, "t1"))
    }

    @Test
    fun `reading consumes the status file`() {
        // Leaving it behind would let a stale status satisfy the next poll of a retried command.
        File(path()).writeText("0")
        CommandSentinel.readExitStatus(temp.root, "t1")
        assertFalse("the status file must be removed once read", File(path()).exists())
    }

    @Test
    fun `an absent file means still running`() {
        assertNull(CommandSentinel.readExitStatus(temp.root, "t1"))
    }

    @Test
    fun `an empty file means not ready yet`() {
        // The shell creates the file when the redirect opens, before printf writes into it.
        File(path()).writeText("")
        assertNull(CommandSentinel.readExitStatus(temp.root, "t1"))
    }

    @Test
    fun `garbage in the file is treated as not ready rather than crashing`() {
        File(path()).writeText("not a number")
        assertNull(CommandSentinel.readExitStatus(temp.root, "t1"))
    }

    @Test
    fun `surrounding whitespace is tolerated`() {
        File(path()).writeText(" 3\n")
        assertEquals(3, CommandSentinel.readExitStatus(temp.root, "t1"))
    }

    @Test
    fun `tokens are isolated from each other`() {
        File(path("a")).writeText("1")
        assertEquals(1, CommandSentinel.readExitStatus(temp.root, "a"))
        assertNull(CommandSentinel.readExitStatus(temp.root, "b"))
    }

    @Test
    fun `clearing removes the file and tolerates its absence`() {
        File(path()).writeText("0")
        CommandSentinel.clear(temp.root, "t1")
        assertFalse(File(path()).exists())
        // A second clear must not throw.
        CommandSentinel.clear(temp.root, "t1")
    }
}
