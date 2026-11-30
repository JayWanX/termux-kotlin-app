package com.termux.app.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for what a tool step carries and what the reasoning row says.
 *
 * Two separate reports are pinned here. Tool steps used to keep only the truncated form, so a long
 * command's output was unrecoverable from the panel; and the reasoning row said "thought for a moment"
 * with no duration, so a turn that took forty seconds looked the same as one that took two.
 */
class TurnStepDetailTest {

    @Test
    fun `a step with both arguments and a result reports having more`() {
        val step = TurnStep(
            label = "send_command",
            detail = "ls -la → exit 0",
            fullArguments = "{\n  \"command\": \"ls -la\"\n}",
            fullResult = "total 24\ndrwxr-xr-x  3 u  u  4096 file",
        )
        assertTrue(step.hasMore)
    }

    @Test
    fun `a step with nothing behind the row does not offer a dialog`() {
        // The affordance must not promise a dialog that would only repeat the row.
        val step = TurnStep(label = "read_terminal", detail = "idle", finished = true)
        assertFalse(step.hasMore)
    }

    @Test
    fun `the full text shows the arguments and then the result`() {
        val step = TurnStep(
            label = "send_command",
            detail = "ls",
            fullArguments = "{\"command\":\"ls\"}",
            fullResult = "a b c",
        )
        val text = step.fullText
        assertTrue("must label the call: $text", text.contains("ARGUMENTS"))
        assertTrue(text.contains("{\"command\":\"ls\"}"))
        assertTrue("must label the outcome: $text", text.contains("RESULT"))
        assertTrue(text.contains("a b c"))
        assertTrue(
            "arguments must come before the result",
            text.indexOf("ARGUMENTS") < text.indexOf("RESULT"),
        )
    }

    @Test
    fun `an error is labelled as one`() {
        val step = TurnStep(
            label = "send_command",
            detail = "exit 127",
            fullResult = "sh: nope: not found",
            finished = true,
            isError = true,
        )
        assertTrue(step.fullText.contains("ERROR"))
        assertFalse(step.fullText.contains("RESULT"))
    }

    @Test
    fun `a step with neither falls back to its detail`() {
        val step = TurnStep(label = "read_file", detail = "12 lines")
        assertEquals("12 lines", step.fullText)
    }

    @Test
    fun `the untruncated result is kept alongside the short one`() {
        // The regression: detail was the only copy and it was truncated to 500 characters, so anything
        // longer could not be read anywhere.
        val long = "x".repeat(4000)
        val step = TurnStep(label = "send_command", detail = long.take(500), fullResult = long)
        assertEquals(4000, step.fullResult.length)
        assertTrue(step.fullText.contains(long))
    }

    @Test
    fun `an empty result is not labelled`() {
        val step = TurnStep(label = "send_command", detail = "", fullArguments = "{}")
        assertFalse(step.fullText.contains("RESULT"))
    }

    @Test
    fun `durations read at a glance`() {
        assertEquals("", AiPanelDuration.format(0L))
        assertEquals("<1s", AiPanelDuration.format(200L))
        assertEquals("1s", AiPanelDuration.format(1_000L))
        assertEquals("2s", AiPanelDuration.format(1_600L))
        assertEquals("59s", AiPanelDuration.format(59_400L))
        assertEquals("1m 5s", AiPanelDuration.format(65_000L))
        assertEquals("2m 0s", AiPanelDuration.format(120_000L))
    }

    @Test
    fun `a short deliberation is not rounded to zero`() {
        // Rounding 200ms to "0s" would make the row look broken for a model that did think.
        assertEquals("<1s", AiPanelDuration.format(1L))
        assertEquals("<1s", AiPanelDuration.format(999L))
    }
}

/** Bridges to the panel's formatter, which lives in a composable file. */
internal object AiPanelDuration {
    fun format(ms: Long): String = formatDuration(ms)
}
