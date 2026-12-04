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

        /** Delta fields that carry reasoning, in the order they should be preferred. */
        private val REASONING_FIELDS = arrayOf("reasoning_content", "reasoning")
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
     * Feeds one response line.
     *
     * @param onReasoning invoked with each reasoning fragment as it arrives. Reasoning is streamed
     *   separately from the answer so the panel can show "thinking" in the place the turn actually
     *   reached, and never mix it into [consume]'s return value.
     * @return the text to render immediately, or null when the line carries no text. Reasoning deltas
     *   are never returned: they are not the answer, and putting them in the answer's place is what made
     *   the thinking appear in the message bubble.
     */
    fun consume(line: String, onReasoning: (String) -> Unit = {}): String? {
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

        choice.optStringOrEmpty("finish_reason").takeIf { it.isNotEmpty() }?.let {
            finishReason = it
        }

        choice.optJSONObject("delta")?.let { delta ->
            delta.optJSONArray("tool_calls")?.let { toolAccumulator.add(it) }
            // Facts are read here and the text reported through the callback, so the reasoning lands in
            // the transcript at the point the turn reached it rather than at the end of the round.
            reasoningDelta(delta)?.let {
                reasoning.append(it)
                onReasoning(it)
            }
            val text = delta.optStringOrEmpty("content")
            if (text.isNotEmpty()) {
                content.append(text)
                return text
            }
        }
        return null
    }

    /**
     * Reads a string field, treating an explicit JSON null as absent.
     *
     * [JSONObject.optString] does **not** fall back to its default for a JSON null: it stringifies the
     * null and returns the four characters `"null"`. Since providers legitimately send
     * `"content": null` on chunks that carry only a role, only a tool call, or only reasoning, that
     * turned every such chunk into the literal word *null* in the assistant bubble — a transcript full
     * of `nullnullnull…` ahead of a perfectly good answer, which is what the "the model keeps printing
     * null" report was. The same trap was already guarded on `finish_reason`; this applies it to every
     * string read instead of to the one field that happened to break first.
     */
    private fun JSONObject.optStringOrEmpty(field: String): String = jsonStringOrEmpty(this, field)

    /** The reasoning fragment of a delta, from whichever field this provider uses. */
    private fun reasoningDelta(delta: JSONObject): String? {
        for (field in REASONING_FIELDS) {
            val value = delta.optStringOrEmpty(field)
            if (value.isNotEmpty()) return value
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
        val text = content.toString()
        val toolCalls = toolAccumulator.build()
        return Completion(
            content = text.ifEmpty { null },
            toolCalls = toolCalls,
            // Kept separately so the panel decides what to do with it. It is deliberately *not* used as
            // a fallback for [content] any more: doing that put hundreds of words of chain of thought
            // into the reply bubble, which is what the "thinking jitters the bubble" report was about.
            reasoning = reasoning.toString().ifEmpty { null },
        )
    }

    /** True when the body carried nothing usable at all. */
    fun isEmpty(): Boolean {
        val completion = result()
        return completion.content == null && completion.toolCalls.isEmpty() &&
            completion.reasoning == null
    }

    /** A short slice of what was received, for an error message the user can act on. */
    fun bodyPreview(): String {
        val text = raw.toString().trim()
        if (text.isEmpty()) return "empty response body"
        return text.take(300)
    }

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

        // Reasoning is kept out of the body here for the same reason as in the streaming path: a
        // reasoning-only reply must not be rendered as the answer.
        val body = message.optStringOrEmpty("content")
        val reasoningText = message.optStringOrEmpty("reasoning_content")
            .ifEmpty { message.optStringOrEmpty("reasoning") }
        choice.optStringOrEmpty("finish_reason").takeIf { it.isNotEmpty() }?.let { finishReason = it }

        val calls = mutableListOf<ToolCall>()
        val array: JSONArray? = message.optJSONArray("tool_calls")
        if (array != null) {
            for (i in 0 until array.length()) {
                val call = array.optJSONObject(i) ?: continue
                val function = call.optJSONObject("function") ?: continue
                val name = function.optStringOrEmpty("name")
                if (name.isEmpty()) continue
                calls += ToolCall(
                    id = call.optStringOrEmpty("id").ifEmpty { "call_$i" },
                    name = name,
                    arguments = function.optStringOrEmpty("arguments").ifBlank { "{}" },
                )
            }
        }

        return Completion(
            content = body.ifEmpty { null },
            toolCalls = calls,
            reasoning = reasoningText.ifEmpty { null },
        )
    }
}

/**
 * Reads a string field, treating an explicit JSON null as absent.
 *
 * [JSONObject.optString] does **not** fall back to its default for a JSON null: it stringifies the
 * null and returns the four characters `"null"`. Providers legitimately send `"content": null` on
 * chunks that carry only a role, only a tool call, or only reasoning, so that turned every such chunk
 * into the literal word *null* in the assistant bubble — a transcript of `nullnullnull…` ahead of a
 * perfectly good answer, which is what the "the model keeps printing null" report was.
 *
 * Top-level, not a member, because [ToolCallAccumulator] has the same trap on `arguments`: a JSON null
 * there prepends `null` to the argument JSON and makes it unparseable, so the tool silently never ran.
 */
internal fun jsonStringOrEmpty(json: JSONObject, field: String): String =
    if (json.isNull(field)) "" else json.optString(field, "")
