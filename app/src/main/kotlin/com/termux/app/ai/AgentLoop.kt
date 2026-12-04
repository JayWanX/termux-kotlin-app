package com.termux.app.ai

import android.os.SystemClock
import com.termux.shared.terminal.TerminalControl
import com.termux.shared.terminal.TerminalSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Events surfaced to the UI while a turn is running. */
sealed interface AgentEvent {
    /**
     * A tool is about to run.
     *
     * The parts are kept separate rather than pre-formatted into [label]: the row picks an icon from
     * [tool] and truncates [subject] on its own.
     */
    data class ToolStep(
        val tool: String,
        val subject: String,
        /** For `send_command`, a few words naming the command's goal, when the model supplied one. */
        val purpose: String = "",
        /** The arguments as the model sent them, untruncated, for the detail dialog. */
        val fullArguments: String = "",
    ) : AgentEvent

    /** A tool finished. [tool] and [subject] identify which call it was. */
    data class ToolFinished(
        val tool: String,
        val subject: String,
        val summary: String,
        /** The complete result, untruncated, for the detail dialog. */
        val fullResult: String = "",
    ) : AgentEvent

    /** The user must approve something; the UI shows a dialog. */
    data class ConfirmationRequired(val summary: String) : AgentEvent

    /** A chunk of assistant text, so the panel can render it as it arrives. */
    data class TextDelta(val text: String) : AgentEvent

    /**
     * The model's thinking, updated as it streams.
     *
     * Carries the whole text assembled so far rather than a fragment, so the panel can replace its block
     * instead of rebuilding one per token. Never emitted unless reasoning is enabled.
     */
    data class ReasoningDelta(
        val text: String,
        val elapsedMs: Long = 0L,
    ) : AgentEvent

    /** Final answer, or an explanation of why the turn ended. */
    data class Final(val text: String) : AgentEvent
}

/** The outcome of one user turn. */
sealed interface AgentResult {
    data class Done(val text: String) : AgentResult
    data class Failed(val message: String) : AgentResult
    data object Cancelled : AgentResult
}

/**
 * The assistant's turn loop.
 *
 * Shape: inject a fresh terminal snapshot, ask the model, run any requested tools, feed the results
 * back, repeat until the model answers in prose. There is no round cap: a turn continues for as many
 * tool calls as the task needs, and can always be stopped with the Stop button.
 *
 * Three details are load-bearing and easy to get wrong:
 *
 * 1. The terminal snapshot is *replaced* each round, not appended. Appending would grow the context
 *    without bound across a dozen rounds.
 * 2. Only the recent conversation is replayed when the terminal is in play, because older turns carry
 *    stale screen contents that actively mislead the model.
 * 3. A destructive tool never runs without confirmation, and the model cannot grant that confirmation
 *    itself by passing a flag.
 */
class AgentLoop(
    private val streamingClient: StreamingChatClient,
    private val registry: ToolRegistry,
    private val config: AiConfig,
) {

    companion object {
        /** How many recent messages to replay. */
        const val HISTORY_LIMIT: Int = 6

        /** Marker used to recognise the ephemeral snapshot message so it can be replaced. */
        private const val SNAPSHOT_PREFIX = "=== Current terminal state ==="

        /** Tools that modify files, so their confirmation toggle is the file one, not the command one. */
        private val FILE_MUTATING_TOOLS = setOf("edit_file", "multi_edit", "write_file")

        /** The system prompt. Short on purpose: every token here costs on every round. */
        val SYSTEM_PROMPT: String = """
            You are an assistant inside Termux (Android). You operate the user's real shell and can read and edit files; paths are absolute or relative to home.

            - Every request already includes a fresh terminal snapshot; call read_terminal only for more detail (scrollback, larger view).
            - Run one command at a time and read its result. Never claim success without seeing exit_status.
            - Full-screen apps (vim/less/top): if the task requires it, send the right key; otherwise explain how to exit.
            - Read before editing; copy old_string verbatim from read_file output. Prefer edit_file/multi_edit over write_file; batch a file's changes into one multi_edit.
            - Destructive actions (delete/move/overwrite, system state, kill processes): state what you are about to do before calling the tool; approval is requested when required.
            - Answer in the user's language. Be concise.
        """.trimIndent()
    }

    /**
     * Runs one turn.
     *
     * @param history the conversation so far, oldest first.
     * @param context the tool context, providing the terminal and confirmation callback.
     * @param onEvent receives progress for the UI.
     */
    suspend fun run(
        history: List<ChatMsg>,
        context: ToolContext,
        onEvent: suspend (AgentEvent) -> Unit,
    ): AgentResult {
        val working = buildWorkingMessages(history)

        try {
            while (true) {
                currentCoroutineContext().ensureActive()

                // Refresh the snapshot every round so the model reasons about the screen as it is now.
                replaceEphemeralSnapshot(working, context.terminal)

                // When this round's request went out. The gap to the completed stream is how long the
                // model spent thinking, which the panel reports beside the reasoning row.
                val roundStartedAt = SystemClock.elapsedRealtime()

                // Streaming so the panel can render text as it is generated instead of waiting for the
                // whole reply. Tool calls are still delivered whole at the end of the stream.
                //
                // The delta callback is not a suspending context, so events are buffered in a channel and
                // drained here, where onEvent can be awaited.
                //
                // **One** channel, not one per kind. Reasoning and answer fragments are produced by the
                // same parser in a single order, and two channels drained by two coroutines have no
                // ordering between them: the answer could be emitted before the thinking it followed,
                // which is exactly the interleaving bug this event model exists to prevent. A single
                // FIFO channel carries the parser's order through untouched.
                val events = Channel<AgentEvent>(capacity = Channel.UNLIMITED)
                var completion: Completion? = null
                var streamError: Throwable? = null
                val reasoningSoFar = StringBuilder()

                coroutineScope {
                    val drain = launch {
                        for (event in events) {
                            onEvent(event)
                        }
                    }
                    streamingClient.stream(
                        working,
                        registry.specs(),
                        // Accumulated here rather than in the drain: the callback already runs in parser
                        // order, so the snapshot sent with each fragment is ordered too.
                        onDelta = { delta -> events.trySend(AgentEvent.TextDelta(delta)) },
                        onReasoning = { fragment ->
                            if (config.reasoning) {
                                reasoningSoFar.append(fragment)
                                events.trySend(
                                    AgentEvent.ReasoningDelta(
                                        text = reasoningSoFar.toString(),
                                        elapsedMs = SystemClock.elapsedRealtime() - roundStartedAt,
                                    ),
                                )
                            }
                        },
                    ).collect { result ->
                        completion = result.getOrNull()
                        streamError = result.exceptionOrNull()
                    }
                    events.close()
                    drain.join()
                }

                val outcome = completion
                    ?: return AgentResult.Failed(
                        // Deliberately specific. This used to be the constant "request failed or was
                        // cancelled", which told the user nothing and had no way to distinguish a
                        // timeout from a proxy reset from a provider that closed the stream early.
                        streamError?.let { it.message ?: it::class.java.simpleName }
                            ?: "请求没有返回任何内容（连接可能被中断）",
                    )

                // Reasoning already reached the panel as it streamed, through ReasoningDelta. Nothing is
                // emitted for it here: a second event at the end of the round would place the block after
                // the text it actually preceded, which is the ordering this turn model exists to keep.
                // With the setting off nothing was forwarded at all, so an unexplained "it thought" row
                // never appears for a user who did not ask for reasoning.

                if (outcome.toolCalls.isEmpty()) {
                    val text = outcome.content?.trim().orEmpty()
                    // A model that reasoned and then said nothing — or whose whole reply was thinking,
                    // with the setting off — would otherwise finish the turn with an empty bubble, which
                    // reads on screen as the assistant having failed silently. Say what happened.
                    if (text.isEmpty() && (outcome.reasoning?.isNotBlank() == true)) {
                        val note = if (config.reasoning) {
                            "模型这次只输出了思考内容，没有给出回答。"
                        } else {
                            "模型这次只输出了思考内容，没有给出回答。可以在设置里开启推理查看模型的思路。"
                        }
                        onEvent(AgentEvent.Final(note))
                        return AgentResult.Done(note)
                    }
                    onEvent(AgentEvent.Final(text))
                    return AgentResult.Done(text)
                }

                working += ChatMsg.assistant(outcome.content, outcome.toolCalls)

                for (call in outcome.toolCalls) {
                    currentCoroutineContext().ensureActive()
                    val result = executeTool(call, context, onEvent)
                    working += ChatMsg.tool(call.id, result.asToolText())
                }
            }
        } catch (e: CancellationException) {
            return AgentResult.Cancelled
        }
    }

    /** Runs one tool call, applying the confirmation policy first. */
    private suspend fun executeTool(
        call: ToolCall,
        context: ToolContext,
        onEvent: suspend (AgentEvent) -> Unit,
    ): ToolResult {
        val risk = registry.riskOf(call.name)
        val arguments = parseArguments(call.arguments)
        // Structured, not a sentence: the row needs the tool for its icon and the subject to truncate, and
        // the confirmation prompt needs the same wording the transcript will show.
        val subject = describeSubject(call.name, arguments, context)
        val purpose = if (call.name == "send_command") {
            arguments.optString("purpose").trim()
        } else {
            ""
        }
        // The row shows a one-line form; the dialog needs what was actually sent.
        onEvent(
            AgentEvent.ToolStep(
                tool = call.name,
                subject = subject,
                purpose = purpose,
                fullArguments = formatArguments(call.arguments),
            ),
        )

        val needsConfirmation = when (risk) {
            RiskLevel.DESTRUCTIVE -> true
            RiskLevel.MUTATING -> if (isFileTool(call.name)) {
                config.confirmFileEdits
            } else {
                config.confirmCommands
            }
            RiskLevel.SAFE -> false
        }

        if (needsConfirmation) {
            // The prompt says what the transcript row will say, so approving and then reading the
            // transcript cannot show two different descriptions of one action.
            val summary = ToolLabel.of(call.name, subject, purpose)
            onEvent(AgentEvent.ConfirmationRequired(summary))
            val approved = context.requestConfirmation(summary)
            if (!approved) {
                val denied = ToolResult.Denied("the user declined this action")
                onEvent(
                    AgentEvent.ToolFinished(
                        tool = call.name,
                        subject = subject,
                        summary = denied.asToolText(),
                        fullResult = denied.asToolText(),
                    ),
                )
                return denied
            }
        }

        val result = registry.invoke(call.name, arguments, context)
        val full = result.asToolText()
        // Truncated for the row, complete for the dialog. The truncation used to be the only copy, so a
        // long command's output was unrecoverable from the panel.
        onEvent(
            AgentEvent.ToolFinished(
                tool = call.name,
                subject = subject,
                summary = full.take(500),
                fullResult = full,
            ),
        )
        return result
    }

    /**
     * Formats the raw argument JSON for display.
     *
     * Pretty-printed where possible: a one-line JSON blob of a file edit is unreadable, and this text is
     * only ever shown in a dialog where there is room for it.
     */
    private fun formatArguments(raw: String): String {
        if (raw.isBlank()) return ""
        val parsed = runCatching { JSONObject(raw) }.getOrNull() ?: return raw
        return runCatching { parsed.toString(2) }.getOrDefault(raw)
    }

    private fun parseArguments(raw: String): JSONObject = try {
        if (raw.isBlank()) JSONObject() else JSONObject(raw)
    } catch (e: Exception) {
        JSONObject()
    }

    /** True for tools that mutate the filesystem rather than the terminal. */
    private fun isFileTool(name: String): Boolean = name in FILE_MUTATING_TOOLS

    /**
     * What a call was pointed at: a path, a command, a key.
     *
     * Display-only and abbreviated: home-relative paths are folded to `~`, because the full prefix is 28
     * characters of "somewhere under home" that would push the identifying part out of a one-line row.
     * The untruncated arguments are still carried separately for the detail dialog, so nothing is lost.
     */
    private fun describeSubject(
        name: String,
        arguments: JSONObject,
        context: ToolContext,
    ): String {
        fun path(value: String): String = PathDisplay.abbreviate(value, context.homeDir)
        return when (name) {
            "send_command" -> arguments.optString("command").trim()
            "send_key" -> arguments.optString("key")
            "read_terminal" -> ""
            "read_file", "edit_file", "multi_edit", "write_file", "delete_file" ->
                path(arguments.optString("path"))
            "list_files" -> path(arguments.optString("path").ifBlank { "~" })
            "move_file" -> {
                val source = path(arguments.optString("source"))
                val destination = path(arguments.optString("destination"))
                if (source.isBlank() && destination.isBlank()) "" else "$source → $destination"
            }
            else -> ""
        }
    }

    /** Builds the initial message list: system prompt plus recent conversation. */
    private fun buildWorkingMessages(history: List<ChatMsg>): MutableList<ChatMsg> {
        val list = mutableListOf<ChatMsg>()
        list += ChatMsg.system(SYSTEM_PROMPT)
        val recent = history.filter {
            it.role == ChatMsg.ROLE_USER || it.role == ChatMsg.ROLE_ASSISTANT
        }.takeLast(HISTORY_LIMIT)
        list += recent
        return list
    }

    /**
     * Replaces the ephemeral snapshot message with a fresh one.
     *
     * Removing the previous snapshot before adding the new one is what keeps the context bounded.
     */
    private suspend fun replaceEphemeralSnapshot(
        messages: MutableList<ChatMsg>,
        terminal: TerminalControl,
    ) {
        messages.removeAll { isEphemeralSnapshot(it) }
        val snapshot = runCatching { terminal.snapshot() }.getOrNull() ?: return
        messages += ChatMsg.user(formatSnapshot(snapshot))
    }

    private fun isEphemeralSnapshot(message: ChatMsg): Boolean =
        message.role == ChatMsg.ROLE_USER &&
            message.content?.startsWith(SNAPSHOT_PREFIX) == true

    private fun formatSnapshot(snapshot: TerminalSnapshot): String = buildString {
        appendLine(SNAPSHOT_PREFIX)
        appendLine("state: ${TerminalTools.describe(snapshot.state)}")
        snapshot.cwd?.let { appendLine("cwd: $it") }
        if (snapshot.isFullScreenApp) appendLine("full-screen application active")
        appendLine("last line: ${snapshot.lastSessionLine}")
        appendLine("--- visible screen ---")
        val screen = snapshot.visibleText
        append(screen.take(3000))
        if (screen.length > 3000 || snapshot.isTruncated) {
            append("\n[screen truncated — call read_terminal for more]")
        }
    }.trim()
}
