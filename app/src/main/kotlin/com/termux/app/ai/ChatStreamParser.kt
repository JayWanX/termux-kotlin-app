package com.termux.app.ai

import org.json.JSONArray
import org.json.JSONObject

/**
 * Turns a chat-completions response body into a [Completion].
 *
 * Split out of [StreamingChatClient] because this is where the silent-failure bugs lived, and they are
 * invisible from the outside: every one of them produced an empty reply with no error, which reads on
 * screen exactly like a model that chose to say nothing. None of them need a network to reproduce, so
 * they are pinned by unit tests against this class instead.
 *
 * Two response shapes are handled:
 *
 * 1. **Server-sent events** — the normal case for `stream: true`, one `data:` line per chunk.
 * 2. **A single JSON object** — what a server that ignores `stream: true` returns. The old parser
 *    dropped every line of this because none of them start with `data:`, so a perfectly good reply
 *    became an empty turn.
 *
 * Reasoning models are handled too: several emit their chain of thought in `reasoning_content` and put
 * the answer in `content` later, or only ever fill `reasoning_content`. Showing nothing in that case
 * was another silent empty turn.
 *
 * The tool-call assembly is delegated to [ToolCallAccumulator], which has its own tests.
 */
class ChatStreamParser {

    companion object {
        /** Cap on the retained raw body, used only for the single-object fallback. */
        const val RAW_BODY_LIMIT = 64 * 1024

        /** Delta fields that carry text, in the order they should be preferred. */
        private val DELTA_TEXT_FIELDS = arrayOf("content", "reasoning_content", "reasoning")
    }

    /** Everything received, for the fallback. Bounded; the fallback only matters for short bodies. */
    private val raw = StringBuilder()

    /** Whether at least one `data:` payload was seen, i.e. whether the reply really was SSE. */
    private var sawSseData = false

    private val content = StringBuilder()
    private val reasoning = StringBuilder()
    private val toolAccumulator = ToolCallAccumulator()

    /** The `finish_reason` of the last chunk, kept for diagnostics. */
    var finishReason: String? = null
        private set

    /**
     * Feeds one line of the response.
     *
     * @return the text to render immediately, or null when the line carries no text.
     */
    fun consume(line: String): String? {
        if (raw.length < RAW_BODY_LIMIT) raw.append(line).append('\n')

        val trimmed = line.trim()
        if (trimmed.isEmpty()) return null
        // `event:` lines and stray comments are part of the SSE framing, not payload.
        if (!trimmed.startsWith("data:")) return null
        sawSseData = true

        val payload = trimmed.removePrefix("data:").trim()
        if (payload == "[DONE]") return null
        if (!payload.startsWith("{")) return null

        val choice = runCatching {
            JSONObject(payload).getJSONArray("choices").getJSONObject(0)
        }.getOrNull() ?: return null

        choice.optString("finish_reason", "").takeIf { it.isNotEmpty() && it != "null" }?.let {
            finishReason = it
        }

        choice.optJSONObject("delta")?.let { delta ->
            delta.optJSONArray("tool_calls")?.let { toolAccumulator.add(it) }
            val text = firstText(delta)
            if (text.isNotEmpty()) {
                if (isReasoningOnly(delta, text)) reasoning.append(text) else content.append(text)
                return text
            }
        }
        return null
    }

    /**
     * The completion assembled from everything consumed so far.
     *
     * Falls back to parsing the whole body as a single JSON object when no SSE payload was ever seen.
     * Without that, a server that answers `stream: true` with a plain completion produced an empty
     * assistant bubble and no error.
     */
    fun result(): Completion {
        if (!sawSseData) {
            singleObjectCompletion()?.let { return it }
        }
        val text = content.toString().ifEmpty { reasoning.toString() }
        val toolCalls = toolAccumulator.build()
        return Completion(
            content = text.ifEmpty { null },
            toolCalls = toolCalls,
        )
    }

    /** True when the body carried nothing usable at all. */
    fun isEmpty(): Boolean {
        val completion = result()
        return completion.content == null && completion.toolCalls.isEmpty()
    }

    /** A short slice of what was received, for an error message the user can act on. */
    fun bodyPreview(): String {
        val text = raw.toString().trim()
        if (text.isEmpty()) return "empty response body"
        return text.take(300)
    }

    private fun firstText(delta: JSONObject): String {
        for (field in DELTA_TEXT_FIELDS) {
            val value = delta.optString(field, "")
            if (value.isNotEmpty()) return value
        }
        return ""
    }

    private fun isReasoningOnly(delta: JSONObject, text: String): Boolean =
        delta.optString("content", "").isEmpty() && text.isNotEmpty()

    /**
     * Reads a non-streaming `chat.completion` body.
     *
     * @return the completion, or null when the body is not one.
     */
    private fun singleObjectCompletion(): Completion? {
        val text = raw.toString().trim()
        if (!text.startsWith("{")) return null
        val json = runCatching { JSONObject(text) }.getOrNull() ?: return null
        val choice = runCatching { json.getJSONArray("choices").getJSONObject(0) }.getOrNull()
            ?: return null
        val message = choice.optJSONObject("message") ?: return null

        val body = message.optString("content", "").ifEmpty {
            message.optString("reasoning_content", "")
        }
        choice.optString("finish_reason", "").takeIf { it.isNotEmpty() }?.let { finishReason = it }

        val calls = mutableListOf<ToolCall>()
        val array: JSONArray? = message.optJSONArray("tool_calls")
        if (array != null) {
            for (i in 0 until array.length()) {
                val call = array.optJSONObject(i) ?: continue
                val function = call.optJSONObject("function") ?: continue
                val name = function.optString("name", "")
                if (name.isEmpty()) continue
                calls += ToolCall(
                    id = call.optString("id", "call_$i").ifEmpty { "call_$i" },
                    name = name,
                    arguments = function.optString("arguments", "{}").ifBlank { "{}" },
                )
            }
        }

        return Completion(content = body.ifEmpty { null }, toolCalls = calls)
    }
}
