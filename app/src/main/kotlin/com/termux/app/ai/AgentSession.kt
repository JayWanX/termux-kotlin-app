package com.termux.app.ai

import com.termux.shared.terminal.TerminalControl
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * One rendered block inside an assistant message.
 *
 * Blocks are kept in the exact order their events arrived, so the panel renders reasoning, tool calls and
 * model text the way the turn actually unfolded instead of grouping every tool call at the top and dumping
 * the answer at the bottom.
 */
sealed interface TurnBlock {
    /** The model reasoned before whatever came next. The full text is kept for the detail dialog. */
    data class Reasoning(
        val text: String,
        val elapsedMs: Long,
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
     * Collapsed by default: tool steps are diagnostic detail, not the answer. Showing a dozen command
     * lines at full size buries the reply the user actually asked for.
     */
    val stepsExpanded: Boolean = false,
    /**
     * How much the model thought before answering, in characters.
     *
     * Retained for the exported transcript, which records counts and durations rather than the reasoning
     * text. The panel shows the duration, not the count.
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

    /**
     * How many of [steps] the tool refused.
     *
     * One place decides this: [AgentSession] marks a step failed when its result starts with "Error" or
     * "Refused", and this summary reads the same flag so the tally and the row colour cannot disagree.
     */
    private fun failedCount(steps: List<TurnStep>): Int = steps.count { it.isError }

    /**
     * A one-line summary of the steps, shown while collapsed.
     *
     * English defaults here; the panel passes localized strings through [stepsSummary] instead.
     */
    val stepsSummary: String
        get() {
            if (steps.isEmpty()) return ""
            val finished = steps.count { it.finished }
            val failed = failedCount(steps)
            return buildString {
                append(if (finished < steps.size) "Running" else "Tool calls")
                append(" · ")
                append(steps.size)
                append(if (steps.size == 1) " step" else " steps")
                if (failed > 0) append(" · ").append(failed).append(" failed")
            }
        }

    /** The same summary, in the user's language. */
    fun stepsSummary(context: android.content.Context): String {
        val steps = steps
        if (steps.isEmpty()) return ""
        val finished = steps.count { it.finished }
        val failed = failedCount(steps)
        val status = if (finished < steps.size) {
            context.getString(com.termux.R.string.assistant_steps_running)
        } else {
            context.getString(com.termux.R.string.assistant_steps_label)
        }
        val count = context.resources.getQuantityString(
            com.termux.R.plurals.assistant_steps_count,
            steps.size,
            steps.size,
        )
        return if (failed > 0) {
            context.getString(com.termux.R.string.assistant_steps_summary_failed, status, count, failed)
        } else {
            context.getString(com.termux.R.string.assistant_steps_summary, status, count)
        }
    }
}

/**
 * A tool step shown under a message.
 *
 * [detail] is the short form that fits on the row. [fullArguments] carries the whole thing — the complete
 * arguments for a call, and the complete result for a finished one — so the row can offer it in a dialog.
 */
data class TurnStep(
    val label: String,
    val detail: String,
    val finished: Boolean = false,
    /** Whether the step produced an error, so the collapsed summary can flag it. */
    val isError: Boolean = false,
    /** The untruncated arguments the model passed, when this step is a call. */
    val fullArguments: String = "",
    /** The untruncated result text, once the step has finished. */
    val fullResult: String = "",
) {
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
) {

    companion object {
        private const val LOG_TAG = "AgentSession"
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

    /** Clears the conversation. */
    fun reset() {
        history.clear()
        _state.value = SessionState(reasoningEnabled = config.reasoning)
    }

    /**
     * Re-reads the reasoning setting, so toggling it in settings takes effect without a restart.
     *
     * Only the next turn is affected: messages already in the transcript keep whatever they recorded.
     */
    fun refreshReasoningSetting() {
        _state.value = _state.value.copy(reasoningEnabled = config.reasoning)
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

        history += ChatMsg.user(trimmed)
        appendMessage(TurnMessage(role = ChatMsg.ROLE_USER, text = trimmed))
        _state.value = _state.value.copy(isRunning = true)

        val assistantMessage = TurnMessage(role = ChatMsg.ROLE_ASSISTANT, text = "")
        appendMessage(assistantMessage)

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
        return result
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
                    label = event.label,
                    detail = event.detail,
                    fullArguments = event.fullArguments,
                )
                replaceMessage(
                    message.copy(blocks = message.blocks + TurnBlock.Step(step)),
                )
            }

            is AgentEvent.ToolFinished -> {
                val message = current.messages.find { it.id == assistantId } ?: return
                val isError = event.summary.startsWith("Error", ignoreCase = true) ||
                    event.summary.startsWith("Refused", ignoreCase = true)
                var updated = false
                val blocks = message.blocks.map { block ->
                    if (!updated && block is TurnBlock.Step &&
                        block.step.label == event.label && !block.step.finished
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
                                    label = event.label,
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
                    blocks + TurnBlock.Text(event.text)
                }
                replaceMessage(
                    message.copy(
                        text = message.text + event.text,
                        blocks = fused,
                    ),
                )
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
                // The streamed text is already present; only overwrite when the final text differs,
                // which happens for locally generated notices.
                if (message.text.isBlank() || message.text != event.text) {
                    val blocks = if (message.blocks.isNotEmpty() && message.blocks.last() is TurnBlock.Text) {
                        message.blocks.dropLast(1) + TurnBlock.Text(event.text)
                    } else {
                        message.blocks + TurnBlock.Text(event.text)
                    }
                    replaceMessage(message.copy(text = event.text, blocks = blocks))
                }
            }
        }
    }

    private fun appendMessage(message: TurnMessage) {
        _state.value = _state.value.copy(messages = _state.value.messages + message)
    }

    private fun replaceMessage(message: TurnMessage) {
        val messages = _state.value.messages.map { if (it.id == message.id) message else it }
        _state.value = _state.value.copy(messages = messages)
    }
}
