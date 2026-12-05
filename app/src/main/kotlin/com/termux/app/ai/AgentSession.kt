package com.termux.app.ai

import com.termux.shared.terminal.TerminalControl
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * One rendered block inside an assistant message.
 *
 * Blocks are kept in the exact order their events arrived, so the panel renders reasoning, tool calls and
 * model text the way the turn actually unfolded instead of grouping every tool call at the top and dumping
 * the answer at the bottom.
 */
sealed interface TurnBlock {
    /**
     * The model reasoned before whatever came next. The full text is kept for the detail dialog.
     *
     * @param finished whether the thinking is over. While false the row says "思考中" with no duration at
     *   all: showing a running count that freezes whenever the model pauses looked broken, and the pause is
     *   exactly when a live timer would stop.
     */
    data class Reasoning(
        val text: String,
        val elapsedMs: Long,
        val finished: Boolean = false,
    ) : TurnBlock

    /** One tool step, filled in as its call and result arrive. */
    data class Step(val step: TurnStep) : TurnBlock

    /** A chunk of model output. Consecutive deltas are fused so streaming does not create one block per token. */
    data class Text(val text: String) : TurnBlock
}

/** One rendered message in the panel. */
data class TurnMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: String,
    val text: String,
    /**
     * The message's content in execution order: reasoning, tool steps and text in the sequence their
     * events were emitted. Kept separately from [text], which remains the plain answer used by the
     * transcript exporter and by callers that only want the prose.
     */
    val blocks: List<TurnBlock> = emptyList(),
    /**
     * Whether the tool steps for this message are expanded.
     *
     * Steps now render inline, one row each, in execution order, so nothing in the panel reads this any
     * more. It is kept because the flag is part of the persisted message shape and removing it would be a
     * schema change for no gain.
     */
    val stepsExpanded: Boolean = false,
    /**
     * Whether the model thought before answering.
     *
     * The reasoning row is driven by the blocks themselves; this pair exists for the exported transcript,
     * which records a count and a duration rather than the text.
     */
    val reasoningChars: Int = 0,
    /**
     * How long the model spent thinking, in milliseconds.
     *
     * Shown beside the reasoning row: "thought for a moment" alone cannot tell a two-second deliberation
     * from a forty-second one.
     */
    val reasoningMs: Long = 0L,
) {
    /** The tool steps of this message, in execution order. */
    val steps: List<TurnStep>
        get() = blocks.mapNotNull { (it as? TurnBlock.Step)?.step }

    companion object {
        /**
         * Builds an assistant message whose blocks are the given steps followed by [text].
         *
         * A convenience for state that comes from somewhere other than a live turn — tests, restored
         * transcripts — where there is no recorded event order to honour.
         */
        fun assistant(
            text: String,
            steps: List<TurnStep> = emptyList(),
            stepsExpanded: Boolean = false,
            reasoningChars: Int = 0,
            reasoningMs: Long = 0L,
        ): TurnMessage = TurnMessage(
            role = ChatMsg.ROLE_ASSISTANT,
            text = text,
            blocks = steps.map { TurnBlock.Step(it) } + if (text.isNotBlank()) {
                listOf(TurnBlock.Text(text))
            } else {
                emptyList()
            },
            stepsExpanded = stepsExpanded,
            reasoningChars = reasoningChars,
            reasoningMs = reasoningMs,
        )
    }

}

/**
 * A tool step shown under a message.
 *
 * The fields are kept apart rather than stored as one pre-formatted sentence: the row needs the tool to
 * choose an icon, the subject to truncate on its own, and the purpose to stand in for a long command. A
 * sentence assembled in the loop could only be drawn as text.
 *
 * [detail] is the short result summary that fits on the row. [fullArguments] carries the whole thing — the
 * complete arguments for a call, and the complete result for a finished one — so the row can offer it in a
 * dialog.
 */
data class TurnStep(
    /** The tool's wire name, e.g. `read_file`. Selects the icon. */
    val tool: String,
    /** The path, command or key the tool acted on, abbreviated for display but untruncated. */
    val subject: String = "",
    /** For `send_command`, a few words naming the command's goal. Shown instead of the raw command. */
    val purpose: String = "",
    val detail: String = "",
    val finished: Boolean = false,
    /** Whether the step produced an error, so the collapsed summary can flag it. */
    val isError: Boolean = false,
    /** The untruncated arguments the model passed, when this step is a call. */
    val fullArguments: String = "",
    /** The untruncated result text, once the step has finished. */
    val fullResult: String = "",
) {
    /** The row's one-line text, e.g. `读取文件：~/scripts/ofm.sh`. */
    val label: String
        get() = ToolLabel.of(tool, subject, purpose)

    /** True when there is more than the row shows, so the row can be perused in full. */
    val hasMore: Boolean
        get() = fullArguments.isNotBlank() || fullResult.isNotBlank()

    /** The text to show in the detail dialog: what was called, then what came back. */
    val fullText: String
        get() = buildString {
            if (fullArguments.isNotBlank()) {
                append("ARGUMENTS\n")
                append(fullArguments.trim())
            }
            if (fullResult.isNotBlank()) {
                if (isNotEmpty()) append("\n\n")
                append(if (isError) "ERROR\n" else "RESULT\n")
                append(fullResult.trim())
            }
            if (isEmpty()) append(detail)
        }
}

/** The panel's observable state. */
data class SessionState(
    val messages: List<TurnMessage> = emptyList(),
    val isRunning: Boolean = false,
    val pendingConfirmation: String? = null,
    /** Whether reasoning is enabled, so the panel can show it as a collapsible section. */
    val reasoningEnabled: Boolean = false,
)

/**
 * One conversation with the assistant.
 *
 * Owns the transcript and adapts the generic [AgentLoop] to something a screen can render. Confirmation
 * requests are surfaced as state and answered through [answerConfirmation], rather than blocking on a
 * dialog inside the loop, so the UI stays a plain function of [state].
 */
class AgentSession(
    private val config: AiConfig,
    private val loop: AgentLoop,
    private val terminal: TerminalControl,
    /**
     * Where turns are written so the conversation survives the panel closing, the screen rotating and the
     * process being killed.
     *
     * Optional and defaulted to a no-op: the session's own logic is what most tests care about, and a
     * session that cannot start without a database would be harder to construct than the thing it tests.
     */
    private val store: AssistantStore? = null,
) {

    companion object {
        private const val LOG_TAG = "AgentSession"

        /**
         * How often a streaming assistant message is written while it is still growing.
         *
         * Every delta would write on every token. Two seconds means a crash loses at most the last two
         * seconds of a reply, which is the part the user would least mind re-reading.
         */
        private const val STREAMING_FLUSH_MS = 2_000L
    }

    private val _state = MutableStateFlow(
        SessionState(reasoningEnabled = config.reasoning),
    )
    val state: StateFlow<SessionState> = _state.asStateFlow()

    /** Conversation history in wire format, replayed to the model on each turn. */
    private val history = mutableListOf<ChatMsg>()

    /** Non-null while the loop waits for the user to approve something. */
    @Volatile
    private var pendingConfirmation: CompletableDeferred<Boolean>? = null

    /** Directories the filesystem tools may touch. The first is treated as `~`. */
    var fileRoots: List<String> = listOf("/data/data/com.termux/files/home")

    /** Stable id for this session, used to keep edit backups separated. */
    val sessionId: String = UUID.randomUUID().toString().take(8)

    /** The stored conversation this session writes to, created on the first message. */
    private var conversationId: String? = null

    /** When the running assistant message was last written, for the streaming flush interval. */
    private var lastFlushAt = 0L

    /** True once this session's transcript was restored from storage, so it is not restored twice. */
    private var restored = false

    /**
     * Scope for storage writes that must not block the event callback.
     *
     * A child of the caller's context via `CoroutineScope`, but intentionally not cancelled with the turn:
     * the writes have to land even when the user stops the turn, which is exactly when a half-finished
     * reply most needs saving.
     */
    private val scope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO,
    )

    /** The id of the stored conversation, for callers that need to act on it. */
    fun conversationId(): String? = conversationId

    /**
     * Releases this session's storage scope.
     *
     * Streaming flushes may still be queued when the panel is disposed; cancelling them here keeps a
     * disposed session from writing to (or reopening) the database after the UI is gone. Finished writes
     * are unaffected — they have already been dispatched to Room.
     */
    fun close() {
        scope.cancel()
    }

    /**
     * Clears the conversation.
     *
     * Starts a new stored conversation rather than deleting the old one: "new conversation" means the
     * current one is finished, and a user who clears by accident should find it in the history.
     */
    fun reset() {
        history.clear()
        conversationId = null
        restored = true
        _state.value = SessionState(
            reasoningEnabled = config.reasoning,
        )
    }

    /**
     * Loads a stored conversation into this session.
     *
     * Replaces the transcript rather than merging: "open this conversation" means this is now what the
     * panel shows. The wire-format history is rebuilt from the prose only, which is all the model is
     * replayed — see AgentLoop.HISTORY_LIMIT.
     */
    suspend fun open(conversationId: String) {
        val store = store ?: return
        val messages = io { store.load(conversationId) }
        this.conversationId = conversationId
        restored = true
        history.clear()
        messages.forEach { message ->
            when (message.role) {
                ChatMsg.ROLE_USER -> history += ChatMsg.user(message.text)
                ChatMsg.ROLE_ASSISTANT -> history += ChatMsg.assistant(message.text)
            }
        }
        _state.value = _state.value.copy(
            messages = messages,
            isRunning = false,
            pendingConfirmation = null,
        )
    }

    /**
     * Restores the most recent stored conversation, once.
     *
     * Called when the panel is opened. A session with nothing stored stays empty, and a session that has
     * already been restored is left alone so re-opening the panel does not reload over an in-flight turn.
     */
    suspend fun restoreLatest() {
        if (restored) return
        val store = store ?: return
        restored = true
        // Load the id together with the messages: without setting conversationId, the next send would
        // create a new stored conversation and leave the restored transcript attached to nothing.
        val (latestId, latest) = io {
            val id = store.latestId() ?: return@io null to emptyList()
            id to store.load(id)
        }
        if (latest.isEmpty()) return
        conversationId = latestId
        latest.forEach { message ->
            when (message.role) {
                ChatMsg.ROLE_USER -> history += ChatMsg.user(message.text)
                ChatMsg.ROLE_ASSISTANT -> history += ChatMsg.assistant(message.text)
            }
        }
        _state.value = _state.value.copy(messages = latest)
    }

    /**
     * Re-reads the reasoning setting, so toggling it in settings takes effect without a restart.
     *
     * Only the next turn is affected: messages already in the transcript keep whatever they recorded.
     */
    fun refreshReasoningSetting() {
        _state.value = _state.value.copy(
            reasoningEnabled = config.reasoning,
        )
    }

    /** Answers a pending confirmation. No-op when nothing is pending. */
    fun answerConfirmation(approved: Boolean) {
        pendingConfirmation?.complete(approved)
        pendingConfirmation = null
        _state.value = _state.value.copy(pendingConfirmation = null)
    }

    /** Expands or collapses the tool steps of one message. */
    fun setStepsExpanded(messageId: String, expanded: Boolean) {
        val messages = _state.value.messages.map { message ->
            if (message.id == messageId) message.copy(stepsExpanded = expanded) else message
        }
        _state.value = _state.value.copy(messages = messages)
    }

    /** Toggles the tool steps of one message. */
    fun toggleSteps(messageId: String) {
        val message = _state.value.messages.find { it.id == messageId } ?: return
        setStepsExpanded(messageId, !message.stepsExpanded)
    }

    /**
     * Sends a user message and runs a turn.
     *
     * The caller is expected to run this inside a lifecycle-aware coroutine; cancellation propagates
     * into the loop and is reported as [AgentResult.Cancelled].
     */
    suspend fun send(text: String): AgentResult {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return AgentResult.Done("")

        val opening = ensureConversation(trimmed)
        history += ChatMsg.user(trimmed)
        val userMessage = TurnMessage(role = ChatMsg.ROLE_USER, text = trimmed)
        appendMessage(userMessage)
        persist(userMessage, force = true)
        _state.value = _state.value.copy(isRunning = true)

        val assistantMessage = TurnMessage(role = ChatMsg.ROLE_ASSISTANT, text = "")
        appendMessage(assistantMessage)
        persist(assistantMessage, force = true)

        val context = object : ToolContext {
            override val terminal: TerminalControl = this@AgentSession.terminal
            override val fileRoots: List<String> = this@AgentSession.fileRoots
            override val sessionId: String = this@AgentSession.sessionId

            override suspend fun requestConfirmation(summary: String): Boolean {
                val deferred = CompletableDeferred<Boolean>()
                pendingConfirmation = deferred
                _state.value = _state.value.copy(pendingConfirmation = summary)
                return try {
                    deferred.await()
                } finally {
                    pendingConfirmation = null
                    _state.value = _state.value.copy(pendingConfirmation = null)
                }
            }
        }

        val result = try {
            loop.run(history, context) { event -> handleEvent(assistantMessage.id, event) }
        } catch (e: Exception) {
            com.termux.shared.logger.Logger.logStackTraceWithMessage(LOG_TAG, "turn failed", e)
            AgentResult.Failed(e.message ?: e::class.java.simpleName)
        } finally {
            _state.value = _state.value.copy(isRunning = false)
        }

        when (result) {
            is AgentResult.Done -> history += ChatMsg.assistant(result.text)
            is AgentResult.Failed -> showFailure(assistantMessage.id, result.message)
            AgentResult.Cancelled -> Unit
        }

        // Written unconditionally, and whatever the outcome: a cancelled or failed turn is still part of
        // the conversation, and the flush that matters most is the one that captures a half-finished reply.
        _state.value.messages.lastOrNull { it.id == assistantMessage.id }?.let {
            persist(it, force = true)
        }
        io { store?.trim(100) }
        return result
    }

    /**
     * Writes [message] to storage.
     *
     * @param force write now regardless of the streaming interval. Used at the boundaries — the user's
     *   message, the assistant message opening, and the end of the turn — where losing the write would lose
     *   something structural rather than a few tokens.
     */
    private suspend fun persist(message: TurnMessage, force: Boolean) {
        val store = store ?: return
        val id = conversationId ?: return
        if (!force) {
            val now = System.currentTimeMillis()
            if (now - lastFlushAt < STREAMING_FLUSH_MS) return
            lastFlushAt = now
        } else {
            lastFlushAt = System.currentTimeMillis()
        }
        val seq = _state.value.messages.indexOfFirst { it.id == message.id }
        if (seq < 0) return
        io { store.save(id, message, seq) }
    }

    /**
     * Opens a stored conversation for this turn, creating one on first use.
     *
     * The title is the user's first message, which is the only thing about a conversation that is known at
     * the moment it starts.
     */
    private suspend fun ensureConversation(firstMessage: String): String? {
        conversationId?.let { return it }
        val store = store ?: return null
        val created = io {
            store.create(
                title = firstMessage,
                model = config.model,
                endpoint = config.apiUrl,
            )
        }
        conversationId = created
        return created
    }

    /**
     * Puts a failure into the assistant's bubble so it is visible without opening a log.
     *
     * Appended rather than only used when the bubble is empty: a turn can stream half an answer and then
     * fail, and replacing that text would throw away the part that did arrive.
     */
    private fun showFailure(assistantId: String, message: String) {
        val current = _state.value
        val bubble = current.messages.find { it.id == assistantId } ?: return
        val endpoint = StreamingChatClient.resolveChatUrl(config.apiUrl).ifBlank { "（未设置）" }
        val note = "请求失败：${message.ifBlank { "未知错误" }}\n\n端点：$endpoint\n模型：${config.model.ifBlank { "（未设置）" }}"
        val text = if (bubble.text.isBlank()) note else bubble.text.trimEnd() + "\n\n" + note
        replaceMessage(bubble.copy(text = text))
    }

    private fun handleEvent(assistantId: String, event: AgentEvent) {
        val current = _state.value
        when (event) {
            is AgentEvent.ToolStep -> {
                val message = current.messages.find { it.id == assistantId } ?: return
                val step = TurnStep(
                    tool = event.tool,
                    subject = event.subject,
                    purpose = event.purpose,
                    fullArguments = event.fullArguments,
                )
                replaceMessage(
                    // Any reasoning before this call is over: the model has moved on to acting.
                    message.copy(blocks = closeReasoning(message.blocks) + TurnBlock.Step(step)),
                )
            }

            is AgentEvent.ToolFinished -> {
                val message = current.messages.find { it.id == assistantId } ?: return
                val isError = event.summary.startsWith("Error", ignoreCase = true) ||
                    event.summary.startsWith("Refused", ignoreCase = true)
                var updated = false
                val blocks = message.blocks.map { block ->
                    // Matched on the tool and subject, not on the rendered label: two calls to the same
                    // tool with the same purpose would otherwise be indistinguishable.
                    if (!updated && block is TurnBlock.Step &&
                        block.step.tool == event.tool &&
                        block.step.subject == event.subject &&
                        !block.step.finished
                    ) {
                        updated = true
                        block.copy(
                            step = block.step.copy(
                                detail = event.summary,
                                finished = true,
                                isError = isError,
                                fullResult = event.fullResult,
                            ),
                        )
                    } else {
                        block
                    }
                }
                if (!updated) {
                    replaceMessage(
                        message.copy(
                            blocks = message.blocks + TurnBlock.Step(
                                TurnStep(
                                    tool = event.tool,
                                    subject = event.subject,
                                    detail = event.summary,
                                    finished = true,
                                    isError = isError,
                                    fullResult = event.fullResult,
                                ),
                            ),
                        ),
                    )
                } else {
                    replaceMessage(message.copy(blocks = blocks))
                }
            }

            is AgentEvent.TextDelta -> {
                // Append incrementally so the panel shows the reply as it is generated. Consecutive
                // deltas fuse into one text block so streaming does not add a block per token.
                val message = current.messages.find { it.id == assistantId } ?: return
                val blocks = message.blocks
                val fused = if (blocks.isNotEmpty() && blocks.last() is TurnBlock.Text) {
                    val last = blocks.last() as TurnBlock.Text
                    blocks.dropLast(1) + last.copy(text = last.text + event.text)
                } else {
                    // Text after a tool call means the thinking is over and the answer has begun.
                    closeReasoning(blocks) + TurnBlock.Text(event.text)
                }
                val updated = message.copy(
                    text = message.text + event.text,
                    blocks = fused,
                )
                replaceMessage(updated)
                // Rate-limited by the event handler itself, so most deltas return immediately.
                persistStreaming(updated)
            }

            is AgentEvent.ReasoningDelta -> {
                // Replace the reasoning block this round is filling in, rather than appending a new one
                // per token. The block belongs where the turn reached it, so it stays ahead of the text
                // that follows it — appending at the end of the round would put it after that text.
                val message = current.messages.find { it.id == assistantId } ?: return
                val blocks = message.blocks
                val block = TurnBlock.Reasoning(text = event.text, elapsedMs = event.elapsedMs)
                val updated = if (blocks.isNotEmpty() && blocks.last() is TurnBlock.Reasoning) {
                    blocks.dropLast(1) + block
                } else {
                    blocks + block
                }
                replaceMessage(
                    message.copy(
                        blocks = updated,
                        reasoningChars = event.text.length,
                        reasoningMs = event.elapsedMs,
                    ),
                )
            }

            is AgentEvent.ConfirmationRequired -> {
                _state.value = current.copy(pendingConfirmation = event.summary)
            }

            is AgentEvent.Final -> {
                val message = current.messages.find { it.id == assistantId } ?: return
                val closed = closeReasoning(message.blocks)
                // The streamed text is already present; only overwrite when the final text differs,
                // which happens for locally generated notices.
                val blocks = if (message.text.isBlank() || message.text != event.text) {
                    if (closed.isNotEmpty() && closed.last() is TurnBlock.Text) {
                        closed.dropLast(1) + TurnBlock.Text(event.text)
                    } else {
                        closed + TurnBlock.Text(event.text)
                    }
                } else {
                    closed
                }
                replaceMessage(message.copy(text = event.text, blocks = blocks))
            }
        }
    }

    /**
     * Marks the last reasoning block as finished.
     *
     * The turn structure is what decides this: once the model calls a tool or starts answering, whatever it
     * thought before that is over, and there is no separate "thinking ended" event to wait for.
     */
    private fun closeReasoning(blocks: List<TurnBlock>): List<TurnBlock> {
        if (blocks.isEmpty()) return blocks
        val last = blocks.last()
        if (last !is TurnBlock.Reasoning || last.finished) return blocks
        return blocks.dropLast(1) + last.copy(finished = true)
    }

    /**
     * Queues a rate-limited write of a streaming message.
     *
     * [handleEvent] is a plain callback, not a suspending context, so the write is launched on this session's
     * own scope. The interval is checked first, so the common case — hundreds of deltas per second — starts
     * no coroutine and does no I/O at all.
     */
    private fun persistStreaming(message: TurnMessage) {
        val store = store ?: return
        val id = conversationId ?: return
        val now = System.currentTimeMillis()
        if (now - lastFlushAt < STREAMING_FLUSH_MS) return
        lastFlushAt = now
        val seq = _state.value.messages.indexOfFirst { it.id == message.id }
        if (seq < 0) return
        scope.launch { io { store.save(id, message, seq) } }
    }

    private fun appendMessage(message: TurnMessage) {
        _state.value = _state.value.copy(messages = _state.value.messages + message)
    }

    private fun replaceMessage(message: TurnMessage) {
        val messages = _state.value.messages.map { if (it.id == message.id) message else it }
        _state.value = _state.value.copy(messages = messages)
    }
}
