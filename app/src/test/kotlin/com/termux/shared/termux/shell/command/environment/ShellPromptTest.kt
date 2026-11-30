package com.termux.shared.termux.shell.command.environment

import com.termux.shared.shell.command.environment.ShellEnvironmentUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for the prompt the app hands to every shell.
 *
 * The prompt has now been wrong twice, both times because it lived somewhere that only took effect on a
 * fresh install or on a shell bash does not treat as a login shell. The second failure is the
 * interesting one and is pinned here: `PS1` exported through the environment is **discarded** when bash
 * starts as a login shell, which is how the login script execs it, so the shell fell back to its
 * compiled-in `-bash-5.3$`. `PROMPT_COMMAND` survives, and re-assigns PS1 before each prompt.
 */
class ShellPromptTest {

    @Test
    fun `the prompt command is exported rather than PS1`() {
        // PS1 in the environment is discarded by a login shell; PROMPT_COMMAND is not. This is the
        // assertion that would have caught the last regression, where an exported PS1 was the fix.
        assertEquals("PROMPT_COMMAND", TermuxShellEnvironment.ENV_PROMPT_COMMAND)
        // PROMPT_COMMAND runs a command, which assigns PS1 — rather than PS1 being the variable the
        // environment delivers.
        assertTrue(TermuxShellEnvironment.ENV_PROMPT_COMMAND_VALUE.contains("PS1="))
    }

    @Test
    fun `the prompt command assigns PS1 from the working directory`() {
        val command = TermuxShellEnvironment.ENV_PROMPT_COMMAND_VALUE
        assertTrue("must assign PS1: $command", command.startsWith("PS1="))
        // `\w` is bash's own idea of the cwd, and shortens $HOME to `~`. A plain `$PWD` would be an
        // absolute path that pushes the cursor off the line in a deep checkout.
        assertTrue("must show the working directory: $command", command.contains("\\w"))
        // The prompt character is the last thing inside the quotes, and a space follows it so typed
        // text does not start against the prompt.
        assertTrue("must end with the prompt char and a space: $command", command.endsWith("\$ '"))
    }

    @Test
    fun `the prompt command does not expand at definition time`() {
        // Single-quoted inside the command, so bash sees `\w` and expands it per prompt. Double quotes
        // would freeze it to the directory the shell started in, which is the bug that makes a prompt
        // look right in a screenshot and wrong the moment you cd.
        val command = TermuxShellEnvironment.ENV_PROMPT_COMMAND_VALUE
        assertTrue("PS1 must be assigned a single-quoted value: $command", command.contains("PS1='"))
    }

    @Test
    fun `deep paths are trimmed`() {
        assertEquals("2", TermuxShellEnvironment.ENV_PROMPT_DIRTRIM_VALUE)
        assertTrue(
            "a trim of at least one keeps the leaf directory visible",
            TermuxShellEnvironment.ENV_PROMPT_DIRTRIM_VALUE.toInt() >= 1,
        )
    }

    @Test
    fun `both variables are valid environment entries`() {
        // They are written into the .env file the shell sources, and a name or value the validator
        // rejects is dropped silently — which would put the prompt back to the compiled-in default with
        // nothing in the log to say why.
        assertTrue(
            ShellEnvironmentUtils.isValidEnvironmentVariableNameValuePair(
                TermuxShellEnvironment.ENV_PROMPT_COMMAND,
                TermuxShellEnvironment.ENV_PROMPT_COMMAND_VALUE,
                false,
            ),
        )
        assertTrue(
            ShellEnvironmentUtils.isValidEnvironmentVariableNameValuePair(
                TermuxShellEnvironment.ENV_PROMPT_DIRTRIM,
                TermuxShellEnvironment.ENV_PROMPT_DIRTRIM_VALUE,
                false,
            ),
        )
    }
}
