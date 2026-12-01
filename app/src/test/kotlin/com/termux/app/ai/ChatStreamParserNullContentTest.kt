package com.termux.app.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Reproduces the "the bubble fills with the literal word null" report.
 *
 * The model's reply is fine — the transcript in the screenshot ends with a perfectly good Chinese
 * sentence — but every other fragment was rendered as `null`. The cause is in this parser, not in the
 * model and not in the renderer: a provider that sends a JSON null for `content` on the deltas that
 * carry only a tool call, only reasoning, or only a role, gets read through
 * `JSONObject.optString("content", "")`, and `optString` does **not** honour its default for a JSON
 * null. It stringifies the null and returns the four characters `"null"`.
 *
 * The parser already defends against exactly this on `finish_reason`, which proves the behaviour was
 * known; the guard was simply never applied to the text fields. These tests pin the fix so it cannot
 * come back.
 *
 * Robolectric for the real `org.json`: the plain JVM classpath stubs it out and would make every
 * assertion below pass for the wrong reason.
 */
@RunWith(RobolectricTestRunner::class)
class ChatStreamParserNullContentTest {

    private fun sse(vararg payloads: String): ChatStreamParser {
        val parser = ChatStreamParser()
        payloads.forEach { parser.consume("data: $it") }
        return parser
    }

    /** A delta whose `content` is a JSON null, exactly as the failing provider sends it. */
    private fun nullContentDelta(extra: String = ""): String =
        """{"choices":[{"delta":{"content":null$extra},"index":0}]}"""

    @Test
    fun `a json null content is not rendered as the word null`() {
        val parser = sse(
            """{"choices":[{"delta":{"role":"assistant","content":null},"index":0}]}""",
            """{"choices":[{"delta":{"content":"让我"},"index":0}]}""",
            """{"choices":[{"delta":{"content":"先看看终端"},"index":0}]}""",
        )

        assertEquals("让我先看看终端", parser.result().content)
    }

    @Test
    fun `null content deltas contribute nothing to the streamed text`() {
        val parser = ChatStreamParser()

        // What the collector forwards to the panel for each line. A null-content chunk must return
        // null, not the string "null", or the bubble grows by four characters per such chunk — which
        // is what produced a screen full of nullnullnull instead of one wrong word.
        val emitted = nullContentDelta().let { parser.consume("data: $it") }

        assertEquals(null, emitted)
    }

    @Test
    fun `many null content deltas do not accumulate`() {
        val parser = ChatStreamParser()
        repeat(50) { parser.consume("data: ${nullContentDelta()}") }
        parser.consume("""data: {"choices":[{"delta":{"content":"你好"},"index":0}]}""")

        assertEquals("你好", parser.result().content)
    }

    @Test
    fun `a reply that is only a tool call has no content, not the text null`() {
        val parser = sse(
            """{"choices":[{"delta":{"content":null,"tool_calls":[{"index":0,"id":"call_1","type":"function","function":{"name":"read_terminal","arguments":""}}]},"index":0}]}""",
            """{"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"{}"}}]},"index":0}]}""",
            """{"choices":[{"delta":{},"finish_reason":"tool_calls","index":0}]}""",
        )

        val completion = parser.result()

        assertEquals("A tool-only turn must not be reported as the text \"null\"", null, completion.content)
        assertEquals(1, completion.toolCalls.size)
        assertEquals("read_terminal", completion.toolCalls[0].name)
    }

    @Test
    fun `a non streaming reply with null content is not the text null`() {
        val parser = ChatStreamParser()
        parser.consume(
            """{"choices":[{"message":{"role":"assistant","content":null,"tool_calls":[{"id":"c1","type":"function","function":{"name":"read_terminal","arguments":"{}"}}]},"index":0}]}""",
        )

        val completion = parser.result()

        assertEquals(null, completion.content)
        assertEquals(1, completion.toolCalls.size)
    }

    @Test
    fun `a non streaming reply with null content but real text elsewhere keeps the text`() {
        val parser = ChatStreamParser()
        parser.consume(
            """{"choices":[{"message":{"role":"assistant","content":null,"reasoning_content":"thinking about it"},"index":0}]}""",
        )

        val completion = parser.result()

        assertEquals(null, completion.content)
        assertNotNull("Reasoning must still be captured on its own", completion.reasoning)
        assertEquals("thinking about it", completion.reasoning)
    }

    @Test
    fun `a null reasoning field is not the text null either`() {
        val parser = sse(
            """{"choices":[{"delta":{"reasoning_content":null,"content":"ok"},"index":0}]}""",
        )

        val completion = parser.result()

        assertEquals("ok", completion.content)
        assertEquals("A null reasoning field must not be captured as the word null", null, completion.reasoning)
    }
}
