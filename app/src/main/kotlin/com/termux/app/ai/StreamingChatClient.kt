package com.termux.app.ai

import com.termux.shared.logger.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * A streaming OpenAI-compatible chat client.
 *
 * Streaming matters for perceived latency: without it the panel shows nothing until the whole answer
 * arrives, which for a long reply looks like a hang. With it, text appears as it is generated.
 *
 * Two protocol details drive the implementation:
 *
 * 1. The reply arrives as server-sent events; each `data:` line carries a delta.
 * 2. **Tool calls also stream**, as fragments keyed by index. They cannot be handed to the loop until
 *    complete, so they are accumulated here and emitted once the stream ends. Dropping them would make
 *    streaming and tools mutually exclusive, which is the limitation this design avoids.
 */
open class StreamingChatClient(
    private val config: AiConfig,
    private val client: OkHttpClient = defaultClient(),
) {

    companion object {
        private const val LOG_TAG = "StreamingChatClient"
        private val JSON = "application/json; charset=utf-8".toMediaType()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            // Streaming responses stay open for the whole generation, so the read timeout is generous.
            .readTimeout(300, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

        /** Suffix that turns a bare base URL into the chat-completions route. */
        private const val CHAT_COMPLETIONS_PATH = "/chat/completions"

        /**
         * Normalises what the user typed into a URL that actually answers.
         *
         * Users (and the provider presets) write the endpoint as a base — `http://127.0.0.1:8900/v1`,
         * as the settings screen even labels it. Posting there returns 404 with an HTML body, which
         * the stream parser then treats as "no content" and reports as a silent empty turn. Appending
         * the route here means both spellings work and the failure mode disappears.
         */
        fun resolveChatUrl(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return ""
            val withoutSlash = trimmed.trimEnd('/')
            return when {
                // Already a full route.
                withoutSlash.endsWith(CHAT_COMPLETIONS_PATH) -> withoutSlash
                // A base that carries its own version segment; just add the route.
                withoutSlash.endsWith("/v1") -> withoutSlash + CHAT_COMPLETIONS_PATH
                // A bare host:port — assume the OpenAI-compatible v1 layout.
                else -> withoutSlash + "/v1" + CHAT_COMPLETIONS_PATH
            }
        }
    }

    /**
     * Runs one streaming turn.
     *
     * Emits text deltas as they arrive. When the stream finishes, [Completion] carries the assembled
     * content and any tool calls that were requested.
     *
     * @param onDelta called for each fragment of the answer.
     * @param onReasoning called for each fragment of the model's thinking, when it produces any. Separate
     *   from [onDelta] so the panel can place the thinking where it happened without ever rendering it as
     *   the answer.
     */
    open fun stream(
        messages: List<ChatMsg>,
        tools: List<ToolSpec>,
        onDelta: (String) -> Unit,
        onReasoning: (String) -> Unit = {},
    ): Flow<Result<Completion>> = callbackFlow {
        val apiUrl = resolveChatUrl(config.apiUrl)
        val model = config.model
        if (apiUrl.isBlank() || model.isBlank()) {
            trySend(
                Result.failure(
                    IllegalStateException(
                        if (apiUrl.isBlank()) "endpoint is empty" else "model is empty",
                    ),
                ),
            )
            close()
            return@callbackFlow
        }

        val body = buildRequestBody(messages, model, tools).toString()
        val request = Request.Builder()
            .url(apiUrl)
            .addHeader("Content-Type", "application/json")
            .addHeader("Accept", "text/event-stream")
            .apply { config.apiKey.takeIf { it.isNotBlank() }?.let { addHeader("Authorization", "Bearer $it") } }
            .post(body.toRequestBody(JSON))
            .build()

        val call = client.newCall(request)

        val thread = Thread {
            val parser = ChatStreamParser()
            // Exactly one result is delivered.
            //
            // This used to be a `try { call.execute().use { ...; return@use } ... }` block, where
            // `return@use` only left the `use` lambda: after a failed response the thread went on to
            // build a Completion from nothing and send it as a *success*. The success overwrote the
            // failure in the collector, so every HTTP error became a silent empty turn. A single
            // emit path with an explicit terminal branch is what prevents that class of bug.
            val outcome: Result<Completion> = try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        val errorBody = response.body?.string().orEmpty()
                        Result.failure(
                            IllegalStateException("HTTP ${response.code}: ${errorBody.take(500)}"),
                        )
                    } else {
                        val source = response.body?.source()
                        if (source == null) {
                            Result.failure(IllegalStateException("empty response body"))
                        } else {
                            while (!source.exhausted()) {
                                val line = source.readUtf8Line() ?: break
                                // Reasoning is forwarded through its own callback, so it reaches the
                                // panel at the point in the turn it was generated rather than being held
                                // until the round ends.
                                parser.consume(line, onReasoning)?.let { onDelta(it) }
                            }
                            val completion = parser.result()
                            // Uses the parser's own verdict rather than re-testing content here:
                            // reasoning now lives in its own field, so a reply that reasoned but said
                            // nothing would otherwise look like the empty-body failure below, and a
                            // model that spent its turn thinking would be reported as broken.
                            if (parser.isEmpty()) {
                                // A successful status with nothing usable in it is still a failure, and
                                // has to say so. Reported with the body so the reason (an HTML error
                                // page, a proxy notice, a provider that needs a different model name)
                                // is visible in the transcript instead of needing logcat.
                                Result.failure(
                                    IllegalStateException(
                                        "the response contained no reply (${parser.bodyPreview()})",
                                    ),
                                )
                            } else {
                                Result.success(completion)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Logger.logError(LOG_TAG, "stream failed: ${e.message}")
                Result.failure(e)
            }

            trySend(outcome)
            close()
        }.apply { isDaemon = true }
        thread.start()

        awaitClose { call.cancel() }
    }.flowOn(Dispatchers.IO)

    private fun buildRequestBody(
        messages: List<ChatMsg>,
        model: String,
        tools: List<ToolSpec>,
    ): JSONObject {
        val array = JSONArray()
        normalizeMessages(messages).forEach { array.put(messageToJson(it)) }

        return JSONObject()
            .put("model", model)
            .put("messages", array)
            .put("stream", true)
            .apply {
                if (tools.isNotEmpty()) {
                    val toolArray = JSONArray()
                    tools.forEach { toolArray.put(it.toJson()) }
                    put("tools", toolArray)
                    put("tool_choice", "auto")
                }
                // Only when the user set one. An absent field is what every OpenAI-compatible endpoint
                // already treats as "use your default"; an explicit null is a different request and some
                // providers reject it, which would break the assistant for users who never touched it.
                config.reasoningEffort.takeIf { it.isNotBlank() }?.let {
                    put("reasoning_effort", it)
                }
            }
    }

    private fun messageToJson(msg: ChatMsg): JSONObject {
        val obj = JSONObject().put("role", msg.role)
        when (msg.role) {
            ChatMsg.ROLE_ASSISTANT -> obj.put("content", msg.content ?: JSONObject.NULL)
            else -> obj.put("content", msg.content.orEmpty())
        }
        if (!msg.toolCalls.isNullOrEmpty()) {
            val calls = JSONArray()
            msg.toolCalls.forEach { call ->
                calls.put(
                    JSONObject()
                        .put("id", call.id)
                        .put("type", "function")
                        .put(
                            "function",
                            JSONObject().put("name", call.name).put("arguments", call.arguments),
                        ),
                )
            }
            obj.put("tool_calls", calls)
        }
        if (!msg.toolCallId.isNullOrBlank()) {
            obj.put("tool_call_id", msg.toolCallId)
        }
        return obj
    }
}

/**
 * Assembles tool calls from streamed fragments.
 *
 * The wire format spreads one logical call across many events: the id and name arrive once, while
 * `arguments` is delivered in arbitrary string chunks. Because the pieces are indexed rather than
 * ordered, they cannot simply be concatenated in arrival order.
 */
class ToolCallAccumulator {

    private data class Partial(
        var id: String = "",
        var name: String = "",
        val arguments: StringBuilder = StringBuilder(),
    )

    private val partials = sortedMapOf<Int, Partial>()

    /** Merges one `tool_calls` delta array. */
    fun add(deltas: JSONArray) {
        for (i in 0 until deltas.length()) {
            val delta = deltas.optJSONObject(i) ?: continue
            val index = delta.optInt("index", partials.size)
            val partial = partials.getOrPut(index) { Partial() }

            // isNull guards, not optString defaults: see jsonStringOrEmpty. A JSON null argument chunk
            // would otherwise prepend the literal "null" and make the argument JSON invalid, so the
            // tool silently never ran.
            jsonStringOrEmpty(delta, "id").takeIf { it.isNotEmpty() }?.let { partial.id = it }
            delta.optJSONObject("function")?.let { function ->
                jsonStringOrEmpty(function, "name").takeIf { it.isNotEmpty() }?.let { partial.name = it }
                jsonStringOrEmpty(function, "arguments").takeIf { it.isNotEmpty() }?.let {
                    partial.arguments.append(it)
                }
            }
        }
    }

    /** The completed calls, ordered by index. Incomplete entries are skipped. */
    fun build(): List<ToolCall> = partials.entries.mapNotNull { (index, partial) ->
        if (partial.name.isEmpty()) return@mapNotNull null
        val arguments = partial.arguments.toString().ifBlank { "{}" }
        ToolCall(
            id = partial.id.ifEmpty { "call_$index" },
            name = partial.name,
            arguments = arguments,
        )
    }

    /** True when at least one call was seen, used to decide whether the loop must act. */
    fun isEmpty(): Boolean = partials.isEmpty()
}
