package com.termux.app.ai

import com.termux.shared.terminal.CommandOutcome
import com.termux.shared.terminal.SessionInfo
import com.termux.shared.terminal.TerminalControl
import com.termux.shared.terminal.TerminalKey
import com.termux.shared.terminal.TerminalSnapshot
import com.termux.shared.terminal.TerminalState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Pins the model-facing text fixes.
 *
 * Three things regress silently because nothing in the UI shows them: the state vocabulary (a Kotlin
 * class name leaking back to the model reads as a different terminal), the truncation markers (a cut
 * screen with no marker reads as the whole screen), and the round-limit turn (without a recorded
 * notice the follow-up "继续" arrives as a second user message with nothing to continue from).
 */
@RunWith(RobolectricTestRunner::class)
class AssistantTextFixTest {

    // ------------------------------------------------------------------ fixtures

    private fun snapshotOf(state: TerminalState, visibleText: String): TerminalSnapshot =
        TerminalSnapshot(
            state = state,
            visibleText = visibleText,
            scrollbackTail = "",
            cursorRow = 0,
            cursorCol = 0,
            rows = 24,
            cols = 80,
        )

    private class StubTerminal(private val outcome: CommandOutcome) : TerminalControl {
        override val state = MutableStateFlow(outcome.state)
        override fun isAttached(): Boolean = true
        override suspend fun snapshot(maxChars: Int): TerminalSnapshot = outcome.snapshot
        override suspend fun send(text: String, enter: Boolean) = Unit
        override suspend fun sendKey(key: TerminalKey) = Unit
        override suspend fun awaitIdle(timeoutMs: Long): TerminalState = outcome.state
        override suspend fun sendCommandWithSentinel(command: String, timeoutMs: Long): CommandOutcome =
            outcome

        override fun sessions(): List<SessionInfo> = emptyList()
        override suspend fun transcript(): String = ""
        override fun selectSession(sessionId: String): Boolean = false
    }

    private fun toolContext(terminal: TerminalControl): ToolContext =
        object : ToolContext {
            override val terminal: TerminalControl = terminal
            override val fileRoots: List<String> = listOf("/data/data/com.termux/files/home")
            override val sessionId: String = "test"
            override suspend fun requestConfirmation(summary: String): Boolean = true
        }

    private class NoopTool : AgentTool {
        override val spec = ToolSpec(
            name = "noop",
            description = "does nothing",
            parameters = JSONObject().put("type", "object"),
            risk = RiskLevel.SAFE,
        )

        override suspend fun invoke(arguments: JSONObject, context: ToolContext): ToolResult =
            ToolResult.Ok("ok")
    }

    // -------------------------------------------------------- state vocabulary

    @Test
    fun `state vocabulary is human text in every state`() {
        assertEquals("no session", TerminalTools.describe(TerminalState.NoSession))
        assertEquals("running", TerminalTools.describe(TerminalState.Busy(0L, 0L)))
        assertEquals("exited (status 2)", TerminalTools.describe(TerminalState.Dead(2)))
        assertEquals("exited", TerminalTools.describe(TerminalState.Dead(null)))
        assertEquals(
            "idle (no output for 1500 ms)",
            TerminalTools.describe(TerminalState.Idle(1500L)),
        )
    }

    // ------------------------------------------------------------ send_command

    @Test
    fun `send_command marks cut output and uses the shared state vocabulary`() = runBlocking {
        val idle = TerminalState.Idle(1000L)
        val outcome = CommandOutcome(0, idle, snapshotOf(idle, "x".repeat(5000)))
        val text = TerminalTools.SendCommandTool()
            .invoke(JSONObject().put("command", "ls"), toolContext(StubTerminal(outcome)))
            .asToolText()

        assertTrue(text, text.contains("exit_status: 0"))
        assertTrue(text, text.contains("state: idle (no output for 1000 ms)"))
        assertFalse("Kotlin class name leaked: $text", text.contains("state: Idle"))
        assertTrue(text, text.contains("[output truncated — read_terminal for scrollback]"))
    }

    @Test
    fun `send_command leaves short output unmarked`() = runBlocking {
        val idle = TerminalState.Idle(1000L)
        val outcome = CommandOutcome(0, idle, snapshotOf(idle, "all good"))
        val text = TerminalTools.SendCommandTool()
            .invoke(JSONObject().put("command", "ls"), toolContext(StubTerminal(outcome)))
            .asToolText()

        assertTrue(text, text.contains("all good"))
        assertFalse("no marker on uncut output: $text", text.contains("truncated"))
    }

    // ---------------------------------------------------------- tool rounds

    @Test
    fun `a turn keeps calling tools until the model answers`() = runBlocking {
        val config = AiConfigForTest.create()
        val captured = mutableListOf<List<ChatMsg>>()

        val client = object : StreamingChatClient(config) {
            var calls = 0

            override fun stream(
                messages: List<ChatMsg>,
                tools: List<ToolSpec>,
                onDelta: (String) -> Unit,
                onReasoning: (String) -> Unit,
            ): Flow<Result<Completion>> {
                // The loop mutates one working list across rounds, so store a copy: without it
                // every captured entry aliases the same list and ends up with the final contents.
                captured += messages.toList()
                calls++
                val completion = if (calls <= 40) {
                    Completion(content = null, toolCalls = listOf(ToolCall("c$calls", "noop", "{}")))
                } else {
                    Completion(content = "ok", toolCalls = emptyList())
                }
                return flowOf(Result.success(completion))
            }
        }

        val idle = TerminalState.Idle(1L)
        val session = AgentSession(
            config = config,
            loop = AgentLoop(client, ToolRegistry(NoopTool()), config),
            terminal = StubTerminal(CommandOutcome(null, idle, snapshotOf(idle, ""))),
        )

        // More tool calls than the old 12-round cap: the loop must keep going until prose arrives.
        val result = session.send("hi")
        assertTrue("expected a normal completion, got $result", result is AgentResult.Done)
        assertEquals("ok", (result as AgentResult.Done).text)
        assertEquals(41, client.calls)
    }
}
