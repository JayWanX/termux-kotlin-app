package com.termux.app.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for what a tool step carries and how its one-line row reads.
 *
 * Two separate reports are pinned here. Tool steps used to keep only a pre-formatted sentence, so the row
 * could not show a per-tool icon or truncate the subject on its own; and the row used to be two lines,
 * which at a dozen steps buried the reply it belonged to.
 */
class TurnStepDetailTest {

    @Test
    fun `a step with both arguments and a result reports having more`() {
        val step = TurnStep(
            tool = "send_command",
            subject = "ls -la",
            detail = "ls -la → exit 0",
            fullArguments = "{\n  \"command\": \"ls -la\"\n}",
            fullResult = "total 24\ndrwxr-xr-x  3 u  u  4096 file",
        )
        assertTrue(step.hasMore)
    }

    @Test
    fun `a step with nothing behind the row does not offer a dialog`() {
        // The affordance must not promise a dialog that would only repeat the row.
        val step = TurnStep(tool = "read_terminal", detail = "idle", finished = true)
        assertFalse(step.hasMore)
    }

    @Test
    fun `the full text shows the arguments and then the result`() {
        val step = TurnStep(
            tool = "send_command",
            subject = "ls",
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
            tool = "send_command",
            subject = "nope",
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
        val step = TurnStep(tool = "read_file", subject = "a.txt", detail = "12 lines")
        assertEquals("12 lines", step.fullText)
    }

    @Test
    fun `the untruncated result is kept alongside the short one`() {
        // The regression: detail was the only copy and it was truncated to 500 characters, so anything
        // longer could not be read anywhere.
        val long = "x".repeat(4000)
        val step = TurnStep(tool = "send_command", subject = "cat", detail = long.take(500), fullResult = long)
        assertEquals(4000, step.fullResult.length)
        assertTrue(step.fullText.contains(long))
    }

    @Test
    fun `an empty result is not labelled`() {
        val step = TurnStep(tool = "send_command", subject = "true", detail = "", fullArguments = "{}")
        assertFalse(step.fullText.contains("RESULT"))
    }

    // ------------------------------------------------------------------ the row

    @Test
    fun `the row names the tool and what it acted on`() {
        val step = TurnStep(tool = "read_file", subject = "~/scripts/ofm.sh")
        assertEquals("读取文件：~/scripts/ofm.sh", step.label)
    }

    @Test
    fun `a purpose stands in for the raw command`() {
        // The user is reading a transcript, not auditing a shell history: when the model says what a
        // command was for, that is what the row shows — and with no verb prefix, because the purpose is
        // already a complete phrase and the prefix is what would push it into an ellipsis.
        val step = TurnStep(
            tool = "send_command",
            subject = "nohup ./ofm.sh start >/dev/null 2>&1 &",
            purpose = "启动 ofm 服务",
        )
        assertEquals("启动 ofm 服务", step.label)
    }

    @Test
    fun `without a purpose the row falls back to the command`() {
        val step = TurnStep(tool = "send_command", subject = "ls -la")
        assertEquals("运行命令：ls -la", step.label)
    }

    @Test
    fun `a tool with nothing to point at shows just its name`() {
        assertEquals("读取终端", TurnStep(tool = "read_terminal").label)
    }

    @Test
    fun `an unknown tool keeps its own name rather than a generic word`() {
        // A new tool appearing under its real name is diagnosable; "unknown action" is not.
        assertEquals("future_tool：x", TurnStep(tool = "future_tool", subject = "x").label)
    }

    // ------------------------------------------------------------------ durations

    @Test
    fun `durations read at a glance`() {
        assertEquals("87ms", AiPanelDuration.format(87L))
        assertEquals("99ms", AiPanelDuration.format(99L))
        assertEquals("0.2s", AiPanelDuration.format(200L))
        assertEquals("0.3s", AiPanelDuration.format(250L))
        assertEquals("1s", AiPanelDuration.format(1_000L))
        assertEquals("3.2s", AiPanelDuration.format(3_200L))
        assertEquals("1.6s", AiPanelDuration.format(1_600L))
        assertEquals("59.4s", AiPanelDuration.format(59_400L))
        assertEquals("1m 5s", AiPanelDuration.format(65_000L))
        assertEquals("2m 0s", AiPanelDuration.format(120_000L))
    }

    @Test
    fun `a fast deliberation is reported in milliseconds`() {
        // Rounding 200ms to "under a second" reported the one fact the user cares about — how fast the
        // turn was — less precisely than a number does. Below 100ms the number is milliseconds; above it
        // a tenth of a second is the clearer unit.
        assertEquals("1ms", AiPanelDuration.format(1L))
        assertEquals("87ms", AiPanelDuration.format(87L))
        assertEquals("0.1s", AiPanelDuration.format(100L))
    }

    @Test
    fun `a whole number of seconds has no decimal point`() {
        assertEquals("4s", AiPanelDuration.format(4_000L))
        assertEquals("4s", AiPanelDuration.format(3_999L))
    }
}

/** Bridges to the panel's formatter, which lives in a composable file. */
internal object AiPanelDuration {
    fun format(ms: Long): String = formatDuration(ms)
}
