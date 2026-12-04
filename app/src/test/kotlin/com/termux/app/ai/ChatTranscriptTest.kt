package com.termux.app.ai

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tests for the exported transcript format.
 *
 * The format is a contract: once a user has a script that reads these files, renaming a field breaks
 * their work. That is why every rule — including which fields are *absent* — is pinned here rather than
 * left to the implementation. It is also the only part of exporting that can be verified without a
 * device, since the system file picker cannot be driven in a unit test.
 *
 * Robolectric for the real `org.json` implementation. The plain JVM test classpath stubs it out with
 * `returnDefaultValues = true`, under which `JSONObject.toString()` returns null — the whole document
 * builder then fails for a reason that has nothing to do with the code under test.
 */
@RunWith(RobolectricTestRunner::class)
class ChatTranscriptTest {

    private fun meta(
        model: String = "deepseek-chat",
        endpoint: String = "https://api.deepseek.com",
        at: Long = 1_700_000_000_000L,
    ) = ChatTranscript.Meta(exportedAtMs = at, model = model, endpoint = endpoint)

    private fun export(messages: List<TurnMessage>, meta: ChatTranscript.Meta = meta()): JSONObject =
        JSONObject(ChatTranscript.toJson(messages, meta))

    @Test
    fun `an empty conversation produces a valid document`() {
        val json = export(emptyList())
        assertEquals(ChatTranscript.SCHEMA, json.getString("schema"))
        assertEquals(0, json.getInt("messageCount"))
        assertEquals(0, json.getJSONArray("messages").length())
    }

    @Test
    fun `the schema carries a version`() {
        // Without one, a consumer cannot tell a format change from a corrupt file.
        val schema = ChatTranscript.SCHEMA
        assertTrue("schema must be namespaced: $schema", schema.startsWith("termux-assistant-transcript/"))
        assertTrue(
            "schema must end in a version number: $schema",
            schema.substringAfterLast('/').toIntOrNull() != null,
        )
    }

    @Test
    fun `both roles round-trip`() {
        val json = export(
            listOf(
                TurnMessage(role = ChatMsg.ROLE_USER, text = "hello"),
                TurnMessage(role = ChatMsg.ROLE_ASSISTANT, text = "hi"),
            ),
        )
        val messages = json.getJSONArray("messages")
        assertEquals(2, json.getInt("messageCount"))
        assertEquals(ChatMsg.ROLE_USER, messages.getJSONObject(0).getString("role"))
        assertEquals("hello", messages.getJSONObject(0).getString("text"))
        assertEquals(ChatMsg.ROLE_ASSISTANT, messages.getJSONObject(1).getString("role"))
    }

    @Test
    fun `message order is preserved`() {
        val texts = (1..5).map { "m$it" }
        val json = export(texts.map { TurnMessage(role = ChatMsg.ROLE_USER, text = it) })
        val messages = json.getJSONArray("messages")
        texts.forEachIndexed { index, expected ->
            assertEquals(expected, messages.getJSONObject(index).getString("text"))
        }
    }

    @Test
    fun `tool steps keep their untruncated arguments and result`() {
        // The regression this guards against: the panel truncates its rows for space, and the export
        // used to carry the shortened form. The file is the only copy the user keeps.
        val longArguments = "{\"command\":\"" + "x".repeat(2000) + "\"}"
        val longResult = "y".repeat(5000)
        val json = export(
            listOf(
                TurnMessage.assistant(
                    text = "done",
                    steps = listOf(
                        TurnStep(
                            tool = "send_command",
                            subject = "ls -la",
                            detail = "short summary",
                            finished = true,
                            fullArguments = longArguments,
                            fullResult = longResult,
                        ),
                    ),
                ),
            ),
        )
        val step = json.getJSONArray("messages").getJSONObject(0)
            .getJSONArray("steps").getJSONObject(0)
        assertEquals(longArguments, step.getString("arguments"))
        assertEquals(longResult, step.getString("result"))
        assertEquals("short summary", step.getString("summary"))
    }

    @Test
    fun `a step records whether it finished and whether it failed`() {
        val json = export(
            listOf(
                TurnMessage.assistant(
                    text = "",
                    steps = listOf(
                        TurnStep("a", detail = "ok", finished = true),
                        TurnStep("b", detail = "boom", finished = true, isError = true),
                        TurnStep("c", detail = "running"),
                    ),
                ),
            ),
        )
        val steps = json.getJSONArray("messages").getJSONObject(0).getJSONArray("steps")
        assertTrue(steps.getJSONObject(0).getBoolean("finished"))
        assertFalse(steps.getJSONObject(0).getBoolean("isError"))
        assertTrue(steps.getJSONObject(1).getBoolean("isError"))
        assertFalse(steps.getJSONObject(2).getBoolean("finished"))
    }

    @Test
    fun `a message without steps omits the field`() {
        // Absent, not an empty array: the two are distinguishable to a consumer and only one is honest.
        val json = export(listOf(TurnMessage(role = ChatMsg.ROLE_USER, text = "hi")))
        val message = json.getJSONArray("messages").getJSONObject(0)
        assertFalse(message.has("steps"))
    }

    @Test
    fun `reasoning is exported as a count and a duration`() {
        val json = export(
            listOf(
                TurnMessage(
                    role = ChatMsg.ROLE_ASSISTANT,
                    text = "answer",
                    reasoningChars = 812,
                    reasoningMs = 4200L,
                ),
            ),
        )
        val reasoning = json.getJSONArray("messages").getJSONObject(0)
            .getJSONObject("reasoning")
        assertEquals(812, reasoning.getInt("chars"))
        assertEquals(4200L, reasoning.getLong("durationMs"))
    }

    @Test
    fun `the thinking itself is exported when it was kept`() {
        // The panel shows the reasoning only behind a dialog, so the file is where a user can read it
        // afterwards. A message with no retained text omits the field rather than writing a blank one.
        val json = export(
            listOf(
                TurnMessage(
                    role = ChatMsg.ROLE_ASSISTANT,
                    text = "answer",
                    blocks = listOf(
                        TurnBlock.Reasoning(text = "先看依赖，再动手。", elapsedMs = 2100L),
                        TurnBlock.Text("answer"),
                    ),
                    reasoningChars = 11,
                    reasoningMs = 2100L,
                ),
            ),
        )
        val reasoning = json.getJSONArray("messages").getJSONObject(0)
            .getJSONObject("reasoning")
        assertEquals("先看依赖，再动手。", reasoning.getString("text"))
    }

    @Test
    fun `a message without reasoning omits the field`() {
        // Absent rather than zeroes: "did not reason" and "reasoned, recorded nothing" must not look
        // the same in a file someone may analyse later.
        val json = export(listOf(TurnMessage(role = ChatMsg.ROLE_ASSISTANT, text = "answer")))
        assertFalse(json.getJSONArray("messages").getJSONObject(0).has("reasoning"))
    }

    @Test
    fun `metadata is recorded`() {
        val json = export(
            emptyList(),
            meta(model = "gpt-4o-mini", endpoint = "https://api.openai.com/v1/chat/completions"),
        )
        assertEquals("gpt-4o-mini", json.getString("model"))
        assertEquals("https://api.openai.com/v1/chat/completions", json.getString("endpoint"))
    }

    @Test
    fun `the timestamp is ISO-8601 in UTC`() {
        // A transcript timestamp is unambiguous only if it says which zone it is in.
        val stamp = ChatTranscript.formatTimestamp(1_700_000_000_000L)
        assertEquals("2023-11-14T22:13:20Z", stamp)
    }

    @Test
    fun `timestamps pad single digits`() {
        // 2024-01-02T03:04:05Z — every field is single-digit here.
        val stamp = ChatTranscript.formatTimestamp(1_704_164_645_000L)
        assertEquals("2024-01-02T03:04:05Z", stamp)
    }

    @Test
    fun `chinese text and emoji survive the round trip`() {
        val text = "目录里有 12 个条目 🎉\n第二行"
        val json = export(listOf(TurnMessage(role = ChatMsg.ROLE_USER, text = text)))
        assertEquals(text, json.getJSONArray("messages").getJSONObject(0).getString("text"))
    }

    @Test
    fun `quotes and backslashes are escaped`() {
        val text = """he said "hi" and wrote C:\path\to\file"""
        val json = export(listOf(TurnMessage(role = ChatMsg.ROLE_ASSISTANT, text = text)))
        assertEquals(text, json.getJSONArray("messages").getJSONObject(0).getString("text"))
    }

    @Test
    fun `code blocks in the reply are preserved verbatim`() {
        val text = "run:\n\n```bash\npkg install python\n```\n\nthen wait"
        val json = export(listOf(TurnMessage(role = ChatMsg.ROLE_ASSISTANT, text = text)))
        assertEquals(text, json.getJSONArray("messages").getJSONObject(0).getString("text"))
    }

    @Test
    fun `the api key never appears in the output`() {
        // Belt and braces: the type has no field for it, and this fails loudly if one is ever added.
        val json = ChatTranscript.toJson(
            listOf(TurnMessage(role = ChatMsg.ROLE_USER, text = "hi")),
            meta(endpoint = "https://api.deepseek.com"),
        )
        assertFalse("the key must not be exported", json.contains("sk-"))
        assertFalse(json.contains("apiKey", ignoreCase = true))
        assertFalse(json.contains("api_key", ignoreCase = true))
    }

    @Test
    fun `the output is indented and readable`() {
        // Diffable by eye, and the file is meant to be opened by a person.
        val json = ChatTranscript.toJson(
            listOf(TurnMessage(role = ChatMsg.ROLE_USER, text = "hi")),
            meta(),
        )
        assertTrue("expected multi-line output", json.lines().size > 3)
        assertTrue("expected indentation", json.lines().any { it.startsWith("  ") })
    }

    @Test
    fun `an assistant message with no text still serialises`() {
        // A turn that only called tools has an empty body at the point it is recorded.
        val json = export(listOf(TurnMessage(role = ChatMsg.ROLE_ASSISTANT, text = "")))
        assertEquals("", json.getJSONArray("messages").getJSONObject(0).getString("text"))
    }
}
