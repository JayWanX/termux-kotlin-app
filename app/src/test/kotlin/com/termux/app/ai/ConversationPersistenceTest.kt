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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tests that a turn is written to storage and can be reopened.
 *
 * The requirement is narrow and easy to get subtly wrong: closing the panel, rotating the screen or a
 * process kill must not lose the conversation, and reopening must produce the same transcript — including
 * the working order of reasoning, tool calls and text, which is the part a naive "save the prose" would
 * silently drop.
 */
@RunWith(RobolectricTestRunner::class)
class ConversationPersistenceTest {

    private class StubTerminal : TerminalControl {
        override val state = MutableStateFlow<TerminalState>(TerminalState.Idle(1000L))
        override fun isAttached(): Boolean = true

        override suspend fun snapshot(maxChars: Int) = TerminalSnapshot(
            state = state.value,
            visibleText = "",
            scrollbackTail = "",
            cursorRow = 0,
            cursorCol = 0,
            rows = 24,
            cols = 80,
        )

        override suspend fun send(text: String, enter: Boolean) = Unit
        override suspend fun sendKey(key: TerminalKey) = Unit
        override suspend fun awaitIdle(timeoutMs: Long) = state.value
        override suspend fun sendCommandWithSentinel(command: String, timeoutMs: Long) =
            CommandOutcome(null, state.value, snapshot())

        override fun sessions() = emptyList<SessionInfo>()
        override suspend fun transcript(): String = ""
        override fun selectSession(sessionId: String): Boolean = false
    }

    /** A client that answers with one tool call and then a final answer. */
    private fun client(config: AiConfig, reasoning: String? = null) =
        object : StreamingChatClient(config) {
            var calls = 0

            override fun stream(
                messages: List<ChatMsg>,
                tools: List<ToolSpec>,
                onDelta: (String) -> Unit,
                onReasoning: (String) -> Unit,
            ): Flow<Result<Completion>> {
                calls++
                if (calls == 1) {
                    if (reasoning != null) onReasoning(reasoning)
                    return flowOf(
                        Result.success(
                            Completion(
                                content = null,
                                toolCalls = listOf(ToolCall("c1", "read_file", "{\"path\":\"~/a.txt\"}")),
                                reasoning = reasoning,
                            ),
                        ),
                    )
                }
                onDelta("完成。")
                return flowOf(
                    Result.success(Completion(content = "完成。", toolCalls = emptyList())),
                )
            }
        }

    private fun session(
        config: AiConfig,
        store: AssistantStore,
        reasoning: String? = null,
    ) = AgentSession(
        config = config,
        loop = AgentLoop(client(config, reasoning), ToolRegistry(ReadTool()), config),
        terminal = StubTerminal(),
        store = store,
    )

    /**
     * A stand-in for `read_file`, declared SAFE.
     *
     * The risk level matters more than the behaviour: the test's client always asks for `read_file`, and an
     * unregistered tool is treated as DESTRUCTIVE, which routes the call through `requestConfirmation` and
     * blocks forever on a prompt no test answers. Registering a SAFE tool is what keeps this a test of
     * persistence rather than of the confirmation flow.
     */
    private class ReadTool : AgentTool {
        override val spec = ToolSpec(
            name = "read_file",
            description = "reads a file",
            parameters = org.json.JSONObject().put("type", "object"),
            risk = RiskLevel.SAFE,
        )

        override suspend fun invoke(arguments: org.json.JSONObject, context: ToolContext): ToolResult =
            ToolResult.Ok("12 lines")
    }

    @Test
    fun `a turn is written and can be reopened`() = runBlocking {
        val config = AiConfigForTest.create()
        val store = FakeAssistantStore()
        val session = session(config, store)

        session.send("帮我看看 a.txt")

        // The panel's own transcript, captured before anything is reloaded.
        val original = session.state.value.messages
        assertEquals(2, original.size)

        val id = session.conversationId()
        assertNotNull("a conversation must be created on the first message", id)
        val reopened = store.load(id!!)
        assertEquals(
            "reopening must reproduce the transcript exactly, tool call included",
            original.map { it.id },
            reopened.map { it.id },
        )
        assertEquals(original.map { it.text }, reopened.map { it.text })
        assertEquals(
            "the tool call must survive, not just the prose",
            original.map { it.blocks.size },
            reopened.map { it.blocks.size },
        )
    }

    @Test
    fun `the block order survives a reopen`() = runBlocking {
        val config = AiConfigForTest.create()
        config.reasoning = true
        val store = FakeAssistantStore()
        val session = session(config, store, reasoning = "先读文件。")

        session.send("看看 a.txt")

        val id = session.conversationId()!!
        val assistant = store.load(id).last()
        val kinds = assistant.blocks.map { it::class.simpleName }
        assertEquals(
            "reasoning, then the call, then the answer — in the order they happened",
            listOf("Reasoning", "Step", "Text"),
            kinds,
        )
        config.reasoning = false
    }

    @Test
    fun `opening a stored conversation replaces the transcript`() = runBlocking {
        val config = AiConfigForTest.create()
        val store = FakeAssistantStore()

        val first = session(config, store)
        first.send("第一个问题")
        val firstId = first.conversationId()!!

        // A second session, as if the panel had been closed and reopened.
        val second = session(config, store)
        second.send("第二个问题")
        assertTrue(second.conversationId() != firstId)

        second.open(firstId)

        assertEquals(
            "opening a conversation must show that conversation",
            store.load(firstId).map { it.text },
            second.state.value.messages.map { it.text },
        )
    }

    @Test
    fun `the wire history is rebuilt from the stored prose`() = runBlocking {
        // The model is replayed prose only (AgentLoop.HISTORY_LIMIT); a restored conversation must be able
        // to continue, which means `history` has to be repopulated, not just the visible transcript.
        val config = AiConfigForTest.create()
        val store = FakeAssistantStore()
        val captured = mutableListOf<List<ChatMsg>>()

        val first = session(config, store)
        first.send("第一个问题")
        val id = first.conversationId()!!

        val recording = object : StreamingChatClient(config) {
            override fun stream(
                messages: List<ChatMsg>,
                tools: List<ToolSpec>,
                onDelta: (String) -> Unit,
                onReasoning: (String) -> Unit,
            ): Flow<Result<Completion>> {
                captured += messages.toList()
                return flowOf(Result.success(Completion(content = "好的", toolCalls = emptyList())))
            }
        }
        val second = AgentSession(
            config = config,
            loop = AgentLoop(recording, ToolRegistry(ReadTool()), config),
            terminal = StubTerminal(),
            store = store,
        )
        second.open(id)
        second.send("继续")

        val replayed = captured.last()
        assertEquals("system must lead", ChatMsg.ROLE_SYSTEM, replayed.first().role)
        assertTrue(
            "the earlier turn must be replayed: $replayed",
            replayed.any { it.content == "第一个问题" },
        )
    }

    @Test
    fun `a new conversation does not delete the old one`() = runBlocking {
        // "New" means the current conversation is finished, not discarded: clearing by accident should
        // still leave it in the history.
        val config = AiConfigForTest.create()
        val store = FakeAssistantStore()
        val session = session(config, store)

        session.send("第一个问题")
        val firstId = session.conversationId()!!
        session.reset()

        assertNull("a reset must start a fresh conversation", session.conversationId())
        assertTrue("the reset transcript is empty", session.state.value.messages.isEmpty())
        assertTrue(
            "the previous conversation must still be stored",
            store.load(firstId).isNotEmpty(),
        )
    }

    @Test
    fun `restoring finds the most recent conversation once`() = runBlocking {
        val config = AiConfigForTest.create()
        val store = FakeAssistantStore()

        val earlier = session(config, store)
        earlier.send("旧问题")
        earlier.reset()
        val later = session(config, store)
        later.send("新问题")

        val reopened = session(config, store)
        reopened.restoreLatest()
        assertEquals(
            "the most recent conversation is the one to show",
            store.load(later.conversationId()!!).map { it.text },
            reopened.state.value.messages.map { it.text },
        )

        // A second restore must not overwrite what is now on screen.
        val before = reopened.state.value.messages
        reopened.restoreLatest()
        assertEquals(before, reopened.state.value.messages)
    }

    @Test
    fun `an empty store restores nothing`() = runBlocking {
        val config = AiConfigForTest.create()
        val session = session(config, FakeAssistantStore())
        session.restoreLatest()
        assertTrue(session.state.value.messages.isEmpty())
    }

    @Test
    fun `a session with no store still works`() = runBlocking {
        // The default, used by most tests and by any caller that has no database. The client fails
        // immediately rather than attempting a real request: with no endpoint configured, the real one
        // would still open a socket and the test would sit on its read timeout.
        val config = AiConfigForTest.create()
        val failing = object : StreamingChatClient(config) {
            override fun stream(
                messages: List<ChatMsg>,
                tools: List<ToolSpec>,
                onDelta: (String) -> Unit,
                onReasoning: (String) -> Unit,
            ): Flow<Result<Completion>> =
                flowOf(Result.failure(IllegalStateException("no endpoint in this test")))
        }
        val session = AgentSession(
            config = config,
            loop = AgentLoop(failing, ToolRegistry(ReadTool()), config),
            terminal = StubTerminal(),
        )
        val result = session.send("hi")
        assertTrue("expected a reported failure, got $result", result is AgentResult.Failed)
        assertNull(session.conversationId())
    }
}
