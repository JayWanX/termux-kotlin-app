package com.termux.app.ai

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The same JSON-null trap as [ChatStreamParserNullContentTest], on the tool-call assembly.
 *
 * `ToolCallAccumulator` reads `arguments` with `optString`, so a provider that sends
 * `"arguments": null` on the opening chunk — which is normal, the arguments arrive split across the
 * following chunks — concatenated the literal word `null` onto the front of the argument JSON. The
 * call then failed to parse and the tool never ran, so the model's request vanished with no error.
 *
 * Leading `null` is worse than a wrong string here: it makes the arguments invalid JSON, so the
 * failure looks like a model that asked for something nonsensical rather than a parser defect.
 */
@RunWith(RobolectricTestRunner::class)
class ToolCallAccumulatorNullArgsTest {

    /** Wraps one delta object in the array shape that `add` expects. */
    private fun one(json: String): JSONArray = JSONArray().put(JSONObject(json))

    @Test
    fun `a null arguments field does not corrupt the argument json`() {
        val accumulator = ToolCallAccumulator()
        accumulator.add(
            one("""{"index":0,"id":"call_1","type":"function","function":{"name":"read_terminal","arguments":null}}"""),
        )
        accumulator.add(one("""{"index":0,"function":{"arguments":"{}"}}"""))

        val calls = accumulator.build()

        assertEquals(1, calls.size)
        assertEquals("read_terminal", calls[0].name)
        assertEquals("{}", calls[0].arguments)
    }

    @Test
    fun `a null id does not become the literal null`() {
        val accumulator = ToolCallAccumulator()
        accumulator.add(one("""{"index":0,"id":null,"function":{"name":"read_terminal","arguments":"{}"}}"""))

        val calls = accumulator.build()

        assertEquals(1, calls.size)
        // Falls back to the generated id rather than the four-character string "null".
        assertEquals("call_0", calls[0].id)
    }

    @Test
    fun `a null name does not produce a call named null`() {
        val accumulator = ToolCallAccumulator()
        accumulator.add(one("""{"index":0,"function":{"name":null,"arguments":"{}"}}"""))

        // A call with no usable name is skipped by build(), which the loop treats as "no tool call";
        // a call literally named "null" would instead be dispatched and fail as an unknown tool.
        assertEquals(0, accumulator.build().size)
    }
}
