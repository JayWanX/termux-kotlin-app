package com.termux.app.ai

import com.termux.shared.terminal.TerminalControl
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/** One rendered message in the panel. */
data class TurnMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: String,
    val text: String,
    val steps: List<TurnStep> = emptyList(),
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
     * A count rather than the text. The panel is a side bar, so several hundred words of chain of thought
     * read to the user as the answer having gone wrong — and rendering it into the bubble means the
     * bubble re-lays-out on every delta, which is where the reported jitter came from. Zero means the
     * model did not reason, or reasoning is switched off.
     */
    val reasoningChars: Int = 0,
    /**
     * How long the model spent thinking, in milliseconds.
     *
     * Shown next to the reasoning row. "Thought for a moment" alone does not distinguish a model that
     * deliberated for two seconds from one that took forty, and the second case is worth knowing about
     * when a turn feels slow.
     */
    val reasoningMs: Long = 0L,
) {
    /**
     * How many of [steps] the tool refused.
     *
     * One place decides this, because two places used to and they disagreed: [AgentSession] marks a
     * step failed when its result starts with "Error" *or* "Refused", while this summary originally
     * matched the detail text against "Error" alone. A refused step was therefore drawn in the error
     * colour while being counted as a success in the "N failed" tally — the summary could read
     * "0 failed" directly above a visibly failed row.
     *
     * Counting `isError` rather than re-deriving the answer from text also means the tally and the row's
     * colour cannot disagree again: both read the same flag.
     */
    private fun failedCount(steps: List<TurnStep>): Int = steps.count { it.isError }

    /**
     * A one-line summary of the steps, shown while collapsed.
     *
     * English defaults here; the panel passes localized strings through [stepsSummary] instead, because
     * a `data class` has no `Context` and this text is user-visible. The panel is the only caller.
     *
     * **Neither end of this line says "Done".** It said "Done · 6 steps · 1 failed", which reads as a
     * statement that the *work* is done — but this row is the tool-call log, and "done" describes the
     * calls, not the turn: the model may go on to call more tools, and "done" next to "1 failed" is
     * contradictory on its face. The row now labels what it is — tool calls — and lets the count and the
     * per-step dots carry the outcome.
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

    /**
     * The same summary, in the user's language.
     *
     * Separate from [stepsSummary] rather than replacing it: the data class stays free of Android
     * dependencies so it can be constructed and asserted on in a plain JVM test, and the panel — which
     * has a `Context` — supplies the strings.
     *
     * The two status words differ in meaning and are not interchangeable: `running` says calls are still
     * arriving, while the settled state names the thing being described.
     */
    fun stepsSummary(context: android.content.Context): String {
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
 * [detail] is the short form that fits on the row. [fullDetail] carries the whole thing — the complete
 * arguments for a call, and the complete result for a finished one — so the row can offer it in a dialog.
 * Keeping them separate is deliberate: the row must stay one or two lines, but truncating the stored
 * value as well would mean the user could never see what a command actually was or what it returned.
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
    val round: Int = 0,
    val maxRounds: Int = AiConfig.DEFAULT_MAX_ROUNDS,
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
        SessionState(maxRounds = config.maxRounds, reasoningEnabled = config.reasoning),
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
        _state.value = SessionState(
            maxRounds = config.maxRounds,
            reasoningEnabled = config.reasoning,
        )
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
        _state.value = _state.value.copy(isRunning = true, round = 0)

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
            // The loop reports expected failures as a return value, but a bug or an unexpected
            // exception would otherwise leave the empty assistant bubble on screen with nothing in it
            // and no hint that anything went wrong.
            com.termux.shared.logger.Logger.logStackTraceWithMessage(LOG_TAG, "turn failed", e)
            AgentResult.Failed(e.message ?: e::class.java.simpleName)
        } finally {
            _state.value = _state.value.copy(isRunning = false)
        }

        when (result) {
            is AgentResult.Done -> history += ChatMsg.assistant(result.text)
            // Surface the reason in the transcript. Without this a failed turn looked identical to a
            // model that silently chose to say nothing, which is exactly the "no reaction" the panel
            // used to show when the endpoint was unreachable.
            is AgentResult.Failed -> showFailure(assistantMessage.id, result.message)
            // Record the notice so the conversation stays well-formed: without an assistant entry
            // the next message would be two user turns in a row, and "继续" would have nothing to
            // refer to. The turn's own tool calls are not replayed (by design), so the wording
            // promises re-orientation from the fresh snapshot, not a resume of the lost context.
            is AgentResult.RoundLimitReached -> history += ChatMsg.assistant(result.message)
            AgentResult.Cancelled -> Unit
        }
        return result
    }

    /**
     * Puts a failure into the assistant's bubble so it is visible without opening a log.
     *
     * The endpoint is included. It is the single fact needed to tell a wrong URL from a wrong model
     * name from a server that is not running, and the settings screen no longer echoes the resolved
     * route, so this is the one place a user can see what was actually called.
     *
     * Appended rather than only used when the bubble is empty: a turn can stream half an answer and
     * then fail, and replacing that text would throw away the part that did arrive. Leaving it alone
     * (the previous behaviour) hid the failure entirely, which is the "no reaction, no error" case.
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
            is AgentEvent.RoundProgress -> {
                _state.value = current.copy(round = event.current, maxRounds = event.max)
            }

            is AgentEvent.ToolStep -> {
                val message = current.messages.find { it.id == assistantId } ?: return
                val updated = message.copy(
                    steps = message.steps + TurnStep(
                        label = event.label,
                        detail = event.detail,
                        fullArguments = event.fullArguments,
                    ),
                )
                replaceMessage(updated)
            }

            is AgentEvent.ToolFinished -> {
                val message = current.messages.find { it.id == assistantId } ?: return
                val steps = message.steps.toMutableList()
                val isError = event.summary.startsWith("Error", ignoreCase = true) ||
                    event.summary.startsWith("Refused", ignoreCase = true)
                val index = steps.indexOfLast { it.label == event.label && !it.finished }
                if (index >= 0) {
                    steps[index] = steps[index].copy(
                        detail = event.summary,
                        finished = true,
                        isError = isError,
                        fullResult = event.fullResult,
                    )
                } else {
                    steps += TurnStep(
                        label = event.label,
                        detail = event.summary,
                        finished = true,
                        isError = isError,
                        fullResult = event.fullResult,
                    )
                }
                replaceMessage(message.copy(steps = steps))
            }

            is AgentEvent.TextDelta -> {
                // Append incrementally so the panel shows the reply as it is generated.
                val message = current.messages.find { it.id == assistantId } ?: return
                replaceMessage(message.copy(text = message.text + event.text))
            }

            is AgentEvent.ReasoningProgress -> {
                // A count, never the text: the panel shows "thought for a moment" as a collapsed line
                // rather than pouring the chain of thought into the reply bubble.
                val message = current.messages.find { it.id == assistantId } ?: return
                replaceMessage(
                    message.copy(
                        reasoningChars = event.chars,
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
                // which happens for locally generated notices such as the round-limit message.
                if (message.text.isBlank() || message.text != event.text) {
                    replaceMessage(message.copy(text = event.text))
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
