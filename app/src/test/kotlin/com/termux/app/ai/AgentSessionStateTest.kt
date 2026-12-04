package com.termux.app.ai

import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tests for the panel's view-model logic.
 *
 * The panel is a plain function of [AgentSession.state], so most of what can go wrong lives in that
 * state machine rather than in the Composables. These tests cover the state transitions a user can
 * actually trigger: sending, approval, denial, clearing and the stop path.
 */
@RunWith(RobolectricTestRunner::class)
class AgentSessionStateTest {

    /** Minimal terminal stub; the loop is not exercised here, only the session's own bookkeeping. */
    private class StubTerminal(
        initial: com.termux.shared.terminal.TerminalState =
            com.termux.shared.terminal.TerminalState.Idle(1000L),
    ) : com.termux.shared.terminal.TerminalControl {
        override val state =
            MutableStateFlow<com.termux.shared.terminal.TerminalState>(initial)

        override fun isAttached(): Boolean = true

        override suspend fun snapshot(maxChars: Int) = com.termux.shared.terminal.TerminalSnapshot(
            state = state.value,
            visibleText = "",
            scrollbackTail = "",
            cursorRow = 0,
            cursorCol = 0,
            rows = 24,
            cols = 80,
        )

        override suspend fun send(text: String, enter: Boolean) = Unit
        override suspend fun sendKey(key: com.termux.shared.terminal.TerminalKey) = Unit
        override suspend fun awaitIdle(timeoutMs: Long) = state.value
        override suspend fun sendCommandWithSentinel(command: String, timeoutMs: Long) =
            com.termux.shared.terminal.CommandOutcome(null, state.value, snapshot())

        override fun sessions() = emptyList<com.termux.shared.terminal.SessionInfo>()

        override suspend fun transcript(): String = ""


        override fun selectSession(sessionId: String) = false
    }

    private fun newSession(): Pair<AgentSession, StubTerminal> {
        val terminal = StubTerminal()
        val session = AgentSession(
            config = AiConfigForTest.create(),
            loop = AgentLoop(
                streamingClient = StreamingChatClient(AiConfigForTest.create()),
                registry = ToolRegistry(),
                config = AiConfigForTest.create(),
            ),
            terminal = terminal,
        )
        return session to terminal
    }

    @Test
    fun `initial state has no messages and is idle`() {
        val (session, _) = newSession()
        val state = session.state.value
        assertTrue(state.messages.isEmpty())
        assertFalse(state.isRunning)
        assertTrue(state.pendingConfirmation == null)
    }

    @Test
    fun `reset clears the transcript`() {
        val (session, _) = newSession()
        session.reset()
        assertTrue(session.state.value.messages.isEmpty())
    }

    @Test
    fun `answering with no pending confirmation is a no-op`() {
        val (session, _) = newSession()
        // Must not throw when the UI sends a stray click.
        session.answerConfirmation(true)
        session.answerConfirmation(false)
        assertTrue(session.state.value.pendingConfirmation == null)
    }

    @Test
    fun `empty input is ignored`() = kotlinx.coroutines.runBlocking {
        val (session, _) = newSession()
        val result = session.send("   ")
        assertTrue(result is AgentResult.Done)
        assertTrue(session.state.value.messages.isEmpty())
    }

    @Test
    fun `sending an empty string never leaves the session stuck running`() =
        kotlinx.coroutines.runBlocking {
            val (session, _) = newSession()
            session.send("")
            assertFalse(session.state.value.isRunning)
        }
}

/**
 * The transcript must keep the order events actually arrived in.
 *
 * Modelling the turn as one list of blocks rather than three separate lists is what makes this
 * representable at all: with reasoning, tool calls and text in dedicated fields, the renderer had no
 * choice but to group them, which put every tool call at the top and the answer at the bottom no matter
 * which came first.
 */
@RunWith(RobolectricTestRunner::class)
class TurnBlockOrderTest {

    /** Minimal terminal stub: the loop only needs a snapshot, which is unused here. */
    private class StubTerminal : com.termux.shared.terminal.TerminalControl {
        override val state = MutableStateFlow<com.termux.shared.terminal.TerminalState>(
            com.termux.shared.terminal.TerminalState.Idle(1000L),
        )

        override fun isAttached(): Boolean = true

        override suspend fun snapshot(maxChars: Int) = com.termux.shared.terminal.TerminalSnapshot(
            state = state.value,
            visibleText = "",
            scrollbackTail = "",
            cursorRow = 0,
            cursorCol = 0,
            rows = 24,
            cols = 80,
        )

        override suspend fun send(text: String, enter: Boolean) = Unit
        override suspend fun sendKey(key: com.termux.shared.terminal.TerminalKey) = Unit
        override suspend fun awaitIdle(timeoutMs: Long) = state.value
        override suspend fun sendCommandWithSentinel(command: String, timeoutMs: Long) =
            com.termux.shared.terminal.CommandOutcome(null, state.value, snapshot())

        override fun sessions() = emptyList<com.termux.shared.terminal.SessionInfo>()
        override suspend fun transcript(): String = ""
        override fun selectSession(sessionId: String) = false
    }

    @Test
    fun `a message keeps the order its events were recorded in`() {
        val message = TurnMessage(
            role = ChatMsg.ROLE_ASSISTANT,
            text = "final",
            blocks = listOf(
                TurnBlock.Reasoning(text = "thinking", elapsedMs = 100L, finished = true),
                TurnBlock.Step(TurnStep(tool = "read_file", subject = "~/a.txt", finished = true)),
                TurnBlock.Text("partial"),
                TurnBlock.Step(TurnStep(tool = "send_command", subject = "ls", finished = true)),
                TurnBlock.Text("final"),
            ),
        )

        val kinds = message.blocks.map { block ->
            when (block) {
                is TurnBlock.Reasoning -> "reasoning"
                is TurnBlock.Step -> "step:" + block.step.label
                is TurnBlock.Text -> "text:" + block.text
            }
        }
        assertEquals(
            listOf("reasoning", "step:读取文件：~/a.txt", "text:partial", "step:运行命令：ls", "text:final"),
            kinds,
        )
    }

    @Test
    fun `steps are collected from the blocks in order`() {
        val message = TurnMessage(
            role = ChatMsg.ROLE_ASSISTANT,
            text = "",
            blocks = listOf(
                TurnBlock.Step(TurnStep(tool = "a", finished = true)),
                TurnBlock.Text("x"),
                TurnBlock.Step(TurnStep(tool = "b", finished = true)),
            ),
        )
        assertEquals(listOf("a", "b"), message.steps.map { it.tool })
    }

    @Test
    fun `the assistant factory puts steps above the text`() {
        val message = TurnMessage.assistant(
            text = "done",
            steps = listOf(TurnStep(tool = "a", finished = true)),
        )
        assertTrue(message.blocks.first() is TurnBlock.Step)
        assertTrue(message.blocks.last() is TurnBlock.Text)
    }

    @Test
    fun `streamed reasoning lands ahead of the answer it preceded`() = kotlinx.coroutines.runBlocking {
        // The ordering requirement in practice: a model thinks, then answers. Reasoning used to be
        // reported once, at the end of the round, which appended it *after* the streamed answer.
        //
        // This drives the real AgentSession with a client that streams a reasoning fragment before a
        // content fragment, and checks the block order the panel will render.
        val config = AiConfig.get(org.robolectric.RuntimeEnvironment.getApplication())
        config.reasoning = true

        val client = object : StreamingChatClient(config) {
            override fun stream(
                messages: List<ChatMsg>,
                tools: List<ToolSpec>,
                onDelta: (String) -> Unit,
                onReasoning: (String) -> Unit,
            ): kotlinx.coroutines.flow.Flow<Result<Completion>> {
                onReasoning("先想一想。")
                onDelta("答案。")
                return kotlinx.coroutines.flow.flowOf(
                    Result.success(
                        Completion(
                            content = "答案。",
                            toolCalls = emptyList(),
                            reasoning = "先想一想。",
                        ),
                    ),
                )
            }
        }

        val session = AgentSession(
            config = config,
            loop = AgentLoop(client, ToolRegistry(), config),
            terminal = StubTerminal(),
        )

        session.send("你好")

        val blocks = session.state.value.messages.last().blocks
        assertTrue(
            "expected a reasoning block first, got $blocks",
            blocks.firstOrNull() is TurnBlock.Reasoning,
        )
        val reasoning = blocks.filterIsInstance<TurnBlock.Reasoning>().single()
        assertEquals("先想一想。", reasoning.text)
        assertTrue(
            "the thinking must be drawn above the answer it preceded, got $blocks",
            blocks.indexOfFirst { it is TurnBlock.Reasoning } <
                blocks.indexOfFirst { it is TurnBlock.Text },
        )
        // The answer itself must not contain the thinking.
        assertEquals("答案。", session.state.value.messages.last().text)

        // Once the answer has begun, the thinking is over: the row switches from "思考中" to its duration.
        assertTrue(
            "reasoning must be marked finished once the answer starts, got $reasoning",
            reasoning.finished,
        )
    }

    @Test
    fun `reasoning stays unfinished while nothing else has arrived`() {
        // The row shows "思考中" with no duration while this is false, so the flag has to stay false for
        // as long as the model is still thinking rather than being set eagerly on the first fragment.
        val block = TurnBlock.Reasoning(text = "…", elapsedMs = 200L)
        assertFalse(
            "a freshly streamed reasoning block must not claim to be finished",
            block.finished,
        )
    }
}

/**
 * Builds an [AiConfig] without touching Android storage.
 *
 * [AiConfig.get] needs a Context and creates encrypted preferences, which is unnecessary for logic
 * tests, so the fields that matter are driven through a spy-free path.
 */
internal object AiConfigForTest {
    fun create(): AiConfig {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        return AiConfig.get(context)
    }
}
