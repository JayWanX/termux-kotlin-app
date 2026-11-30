package com.termux.app.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tests for reading a chat-completions reply.
 *
 * Every bug fixed here had the same symptom on screen — a user sends a message, nothing happens, and
 * no error appears — so each case is pinned explicitly. None needs a network, a server, or a model.
 *
 * Robolectric for the real `org.json` implementation: the plain JVM test classpath stubs it out with
 * `returnDefaultValues = true`, which would make every parse return an empty object and every one of
 * these tests pass for the wrong reason.
 */
@RunWith(RobolectricTestRunner::class)
class ChatStreamParserTest {

    private fun sse(vararg payloads: String): ChatStreamParser {
        val parser = ChatStreamParser()
        payloads.forEach { parser.consume("data: $it") }
        return parser
    }

    private fun delta(content: String): String =
        """{"choices":[{"delta":{"content":"$content"},"index":0}]}"""

    private fun done(): String = "[DONE]"

    @Test
    fun `streamed deltas are concatenated`() {
        val parser = sse(delta("Hel"), delta("lo"), delta(" there"), done())
        assertEquals("Hello there", parser.result().content)
    }

    @Test
    fun `a plain json reply is read even though it is not sse`() {
        // The case that produced a silent empty turn: a server that ignores `stream: true` answers
        // with one JSON object, no line of which starts with `data:`, so the old parser kept nothing.
        val parser = ChatStreamParser()
        parser.consume(
            """{"choices":[{"message":{"role":"assistant","content":"你好"},"finish_reason":"stop"}]}""",
        )
        assertEquals("你好", parser.result().content)
        assertEquals("stop", parser.finishReason)
    }

    @Test
    fun `a pretty-printed json reply is read across lines`() {
        val parser = ChatStreamParser()
        listOf(
            "{",
            """  "choices": [""",
            """    { "message": { "content": "multi-line" }, "finish_reason": "stop" }""",
            "  ]",
            "}",
        ).forEach { parser.consume(it) }
        assertEquals("multi-line", parser.result().content)
    }

    @Test
    fun `an empty reply is reported as empty rather than as a successful blank`() {
        val parser = sse(done())
        assertTrue(parser.isEmpty())
        assertNull(parser.result().content)
    }

    @Test
    fun `a body that is not json at all is empty and previews what arrived`() {
        // An HTML error page from a reverse proxy, or a redirect notice, looks exactly like this.
        val parser = ChatStreamParser()
        parser.consume("<html><body>404 Not Found</body></html>")
        assertTrue(parser.isEmpty())
        assertTrue(parser.bodyPreview().contains("404"))
    }

    @Test
    fun `tool calls streamed in fragments are assembled`() {
        val parser = ChatStreamParser()
        parser.consume(
            """data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"c1","function":{"name":"read_terminal"}}]}}]}""",
        )
        parser.consume(
            """data: {"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"{}"}}]}}]}""",
        )
        val calls = parser.result().toolCalls
        assertEquals(1, calls.size)
        assertEquals("read_terminal", calls[0].name)
        assertEquals("c1", calls[0].id)
    }

    @Test
    fun `a completion with only tool calls and no prose is not empty`() {
        val parser = ChatStreamParser()
        parser.consume(
            """data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"c1","function":{"name":"read_terminal","arguments":"{}"}}]}}]}""",
        )
        assertFalse("a tool-only turn must not be discarded", parser.isEmpty())
    }

    @Test
    fun `reasoning is kept out of the answer`() {
        // The answer is what the preview and the transcript show. Reasoning models put their chain of
        // thought in `reasoning_content` and the answer in `content`; taking whichever arrived first
        // put the thinking in the reply bubble, hundreds of words of it, one delta at a time.
        val parser = ChatStreamParser()
        parser.consume("""data: {"choices":[{"delta":{"reasoning_content":"thinking"}}]}""")
        parser.consume("""data: {"choices":[{"delta":{"content":"answer"}}]}""")
        assertEquals("answer", parser.result().content)
        assertEquals("thinking", parser.result().reasoning)
    }

    @Test
    fun `reasoning deltas are never streamed as answer text`() {
        // consume()'s return value drives the render. Returning reasoning here is what made the bubble
        // jitter: each fragment re-measured a bubble the user was reading.
        val parser = ChatStreamParser()
        val emitted = parser.consume(
            """data: {"choices":[{"delta":{"reasoning_content":"step one"}}]}""",
        )
        assertEquals(null, emitted)
        // The content delta is still streamed normally.
        assertEquals(
            "answer",
            parser.consume("""data: {"choices":[{"delta":{"content":"answer"}}]}"""),
        )
    }

    @Test
    fun `a reasoning-only reply keeps the reasoning separate`() {
        // Previously folded into `content` as a fallback, which is why the thinking showed up as the
        // message. It is now reported through its own field and the answer stays empty.
        val parser = ChatStreamParser()
        parser.consume("""data: {"choices":[{"delta":{"reasoning_content":"only this"}}]}""")
        val completion = parser.result()
        assertEquals(null, completion.content)
        assertEquals("only this", completion.reasoning)
    }

    @Test
    fun `a body with only reasoning is not reported as an empty turn`() {
        // The body did contain something; reporting it as empty produced a failure for a reply that did
        // arrive. isEmpty() therefore counts reasoning as content.
        val parser = ChatStreamParser()
        parser.consume("""data: {"choices":[{"delta":{"reasoning_content":"only this"}}]}""")
        assertFalse(parser.isEmpty())
    }

    @Test
    fun `reasoning in a non-streamed body is also kept separate`() {
        val parser = ChatStreamParser()
        parser.consume(
            """
            {"choices":[{"message":{"content":"answer","reasoning_content":"thinking"},
            "finish_reason":"stop"}]}
            """.trimIndent(),
        )
        val completion = parser.result()
        assertEquals("answer", completion.content)
        assertEquals("thinking", completion.reasoning)
    }

    @Test
    fun `sse framing lines are ignored`() {
        val parser = ChatStreamParser()
        parser.consume("event: message")
        parser.consume("")
        parser.consume(": keep-alive comment")
        parser.consume("data: ${delta("ok")}")
        assertEquals("ok", parser.result().content)
    }

    @Test
    fun `a truncated sse payload does not discard what already arrived`() {
        val parser = ChatStreamParser()
        parser.consume("data: ${delta("partial")}")
        parser.consume("""data: {"choices":[{"delta":{"content":"unterminated""")
        assertEquals("partial", parser.result().content)
    }

    @Test
    fun `the delta callback receives text as it arrives`() {
        val parser = ChatStreamParser()
        val seen = mutableListOf<String>()
        listOf(delta("a"), delta("b")).forEach { parser.consume("data: $it")?.let(seen::add) }
        assertEquals(listOf("a", "b"), seen)
    }

    @Test
    fun `a tool-only message reads its calls`() {
        val parser = ChatStreamParser()
        parser.consume(
            """{"choices":[{"message":{"role":"assistant","content":null,"tool_calls":[{"id":"call_0","type":"function","function":{"name":"send_command","arguments":"{\"command\":\"ls\"}"}}]},"finish_reason":"tool_calls"}]}""",
        )
        val calls = parser.result().toolCalls
        assertEquals(1, calls.size)
        assertEquals("send_command", calls[0].name)
        assertEquals("""{"command":"ls"}""", calls[0].arguments)
        assertEquals("tool_calls", parser.finishReason)
    }
}
